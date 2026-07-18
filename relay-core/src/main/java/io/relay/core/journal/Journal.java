package io.relay.core.journal;

import io.relay.core.model.Event;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import io.relay.core.model.StepResult;
import io.relay.core.util.Json;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Append-only JSONL journal of every event's full lifecycle: the received payload,
 * each node attempt (with the payload snapshot after it), and the terminal status.
 * This is what makes any historical event replayable through time travel.
 *
 * A capped in-memory index serves the UI; older events are reconstructed by
 * scanning the day files on demand.
 */
public class Journal {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int MEMORY_CAP = 2000;

    private final Path dir;
    private final Map<String, ExecutionRecord> byId = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ExecutionRecord> eldest) {
            return size() > MEMORY_CAP;
        }
    };
    private BufferedWriter writer;
    private LocalDate writerDay;

    public Journal(Path dataDir) {
        this.dir = dataDir.resolve("journal");
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        loadRecent();
    }

    public synchronized void onReceived(Event e, String resumedFrom) {
        ExecutionRecord r = ExecutionRecord.of(e);
        r.resumedFrom = resumedFrom;
        byId.put(e.id(), r);
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("t", "received");
        line.put("event", e);
        if (resumedFrom != null) {
            line.put("resumedFrom", resumedFrom);
        }
        append(line);
    }

    public synchronized void onStep(String eventId, StepResult step) {
        ExecutionRecord r = byId.get(eventId);
        if (r != null) {
            r.steps.add(step);
            r.status = StepResult.RETRY.equals(step.status())
                    ? EventStatus.RETRYING.name()
                    : EventStatus.RUNNING.name();
        }
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("t", "step");
        line.put("eventId", eventId);
        line.put("step", step);
        append(line);
    }

    public synchronized void onTerminal(String eventId, EventStatus status, String error) {
        ExecutionRecord r = byId.get(eventId);
        if (r != null) {
            r.status = status.name();
            r.finishedAt = System.currentTimeMillis();
            r.error = error;
        }
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("t", "terminal");
        line.put("eventId", eventId);
        line.put("status", status.name());
        line.put("error", error);
        line.put("ts", System.currentTimeMillis());
        append(line);
    }

    public synchronized List<ExecutionRecord> recent(int limit, String pipelineId) {
        List<ExecutionRecord> all = new ArrayList<>(byId.values());
        List<ExecutionRecord> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < limit; i--) {
            ExecutionRecord r = all.get(i);
            if (pipelineId == null || pipelineId.equals(r.pipelineId)) {
                out.add(r);
            }
        }
        return out;
    }

    /** Finds an execution: memory first, then a scan of the journal files (newest day first). */
    public ExecutionRecord find(String eventId) {
        synchronized (this) {
            ExecutionRecord r = byId.get(eventId);
            if (r != null) {
                return r;
            }
        }
        return scanFiles(eventId);
    }

    private ExecutionRecord scanFiles(String eventId) {
        List<Path> files = listDayFiles();
        for (Path file : files) {
            ExecutionRecord r = null;
            try (Stream<String> lines = Files.lines(file)) {
                for (String line : (Iterable<String>) lines::iterator) {
                    if (!line.contains(eventId)) {
                        continue;
                    }
                    Map<String, Object> rec = Json.readMap(line);
                    r = applyLine(r, rec, eventId);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private ExecutionRecord applyLine(ExecutionRecord r, Map<String, Object> rec, String eventId) {
        String t = String.valueOf(rec.get("t"));
        switch (t) {
            case "received" -> {
                Event e = Json.MAPPER.convertValue(rec.get("event"), Event.class);
                if (eventId.equals(e.id())) {
                    r = ExecutionRecord.of(e);
                    r.resumedFrom = rec.get("resumedFrom") == null ? null : String.valueOf(rec.get("resumedFrom"));
                }
            }
            case "step" -> {
                if (r != null && eventId.equals(rec.get("eventId"))) {
                    r.steps.add(Json.MAPPER.convertValue(rec.get("step"), StepResult.class));
                }
            }
            case "terminal" -> {
                if (r != null && eventId.equals(rec.get("eventId"))) {
                    r.status = String.valueOf(rec.get("status"));
                    r.error = rec.get("error") == null ? null : String.valueOf(rec.get("error"));
                    r.finishedAt = rec.get("ts") instanceof Number n ? n.longValue() : null;
                }
            }
            default -> { /* unknown line type: ignore */ }
        }
        return r;
    }

    /** Rebuilds the in-memory index from the most recent day files at startup. */
    private void loadRecent() {
        List<Path> files = listDayFiles();
        // newest-first list; replay the two most recent days oldest-first
        List<Path> toLoad = files.subList(0, Math.min(2, files.size())).reversed();
        for (Path file : toLoad) {
            try (Stream<String> lines = Files.lines(file)) {
                for (String line : (Iterable<String>) lines::iterator) {
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        replayIntoMemory(Json.readMap(line));
                    } catch (RuntimeException ignored) {
                        // torn last line after a crash: skip
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private void replayIntoMemory(Map<String, Object> rec) {
        String t = String.valueOf(rec.get("t"));
        switch (t) {
            case "received" -> {
                Event e = Json.MAPPER.convertValue(rec.get("event"), Event.class);
                ExecutionRecord r = ExecutionRecord.of(e);
                r.resumedFrom = rec.get("resumedFrom") == null ? null : String.valueOf(rec.get("resumedFrom"));
                byId.put(e.id(), r);
            }
            case "step" -> {
                ExecutionRecord r = byId.get(String.valueOf(rec.get("eventId")));
                if (r != null) {
                    r.steps.add(Json.MAPPER.convertValue(rec.get("step"), StepResult.class));
                }
            }
            case "terminal" -> {
                ExecutionRecord r = byId.get(String.valueOf(rec.get("eventId")));
                if (r != null) {
                    r.status = String.valueOf(rec.get("status"));
                    r.error = rec.get("error") == null ? null : String.valueOf(rec.get("error"));
                    r.finishedAt = rec.get("ts") instanceof Number n ? n.longValue() : null;
                }
            }
            default -> { /* ignore */ }
        }
    }

    private List<Path> listDayFiles() {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().matches("events-\\d{8}\\.jsonl"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void append(Map<String, Object> line) {
        try {
            LocalDate today = LocalDate.now();
            if (writer == null || !today.equals(writerDay)) {
                if (writer != null) {
                    writer.close();
                }
                writer = Files.newBufferedWriter(dir.resolve("events-" + DAY.format(today) + ".jsonl"),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                writerDay = today;
            }
            writer.write(Json.write(line));
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized void close() {
        try {
            if (writer != null) {
                writer.close();
                writer = null;
            }
        } catch (IOException ignored) {
        }
    }
}
