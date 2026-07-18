package io.relay.core.dlq;

import io.relay.core.model.Event;
import io.relay.core.util.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dead letter queue persisted as an append-only JSONL ledger ("add" and "status"
 * actions), reduced into memory at startup. Append-only keeps it crash-safe
 * without any rewrite-in-place risk.
 */
public class DeadLetterStore {

    private final Path file;
    private final Map<String, DeadLetter> byId = new LinkedHashMap<>();

    public DeadLetterStore(Path dataDir) {
        Path dir = dataDir.resolve("dlq");
        this.file = dir.resolve("dead-letters.jsonl");
        try {
            Files.createDirectories(dir);
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file)) {
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        reduce(Json.readMap(line));
                    } catch (RuntimeException ignored) {
                        // torn last line after a crash: skip
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void reduce(Map<String, Object> rec) {
        String action = String.valueOf(rec.get("action"));
        if (action.equals("add")) {
            DeadLetter dl = Json.MAPPER.convertValue(rec.get("dl"), DeadLetter.class);
            byId.put(dl.id, dl);
        } else if (action.equals("status")) {
            DeadLetter dl = byId.get(String.valueOf(rec.get("id")));
            if (dl != null) {
                dl.status = String.valueOf(rec.get("status"));
            }
        }
    }

    public synchronized DeadLetter add(Event event, int nodeIndex, String nodeId, int attempts,
                                       String error, Map<String, Object> payload, Map<String, Object> meta) {
        DeadLetter dl = new DeadLetter();
        dl.id = UUID.randomUUID().toString().substring(0, 8);
        dl.event = event;
        dl.nodeIndex = nodeIndex;
        dl.nodeId = nodeId;
        dl.attempts = attempts;
        dl.error = error;
        dl.payload = payload;
        dl.meta = meta;
        dl.ts = System.currentTimeMillis();
        byId.put(dl.id, dl);
        append(Map.of("action", "add", "dl", dl));
        return dl;
    }

    public synchronized void markReplayed(String id) {
        DeadLetter dl = byId.get(id);
        if (dl != null) {
            dl.status = DeadLetter.REPLAYED;
            append(Map.of("action", "status", "id", id, "status", DeadLetter.REPLAYED));
        }
    }

    public synchronized DeadLetter get(String id) {
        return byId.get(id);
    }

    public synchronized List<DeadLetter> list() {
        List<DeadLetter> out = new ArrayList<>(byId.values());
        return out.reversed();
    }

    public synchronized long pendingCount() {
        return byId.values().stream().filter(d -> DeadLetter.DEAD.equals(d.status)).count();
    }

    private void append(Map<String, Object> rec) {
        try {
            Files.writeString(file, Json.write(rec) + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
