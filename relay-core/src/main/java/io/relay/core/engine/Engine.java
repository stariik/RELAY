package io.relay.core.engine;

import io.relay.core.dlq.DeadLetter;
import io.relay.core.dlq.DeadLetterStore;
import io.relay.core.idempotency.IdempotencyStore;
import io.relay.core.journal.Journal;
import io.relay.core.model.Event;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import io.relay.core.model.StepResult;
import io.relay.core.pipeline.PipelineDef;
import io.relay.core.pipeline.PipelineParser;
import io.relay.core.pipeline.RetryPolicy;
import io.relay.core.queue.EventQueue;
import io.relay.core.queue.WorkItem;
import io.relay.core.util.Json;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The RELAY engine: sources emit events, workers (virtual threads) pull work items
 * off the queue and walk them through the pipeline's nodes. Failures retry with
 * exponential backoff by re-enqueueing a WorkItem that resumes AT the failed node
 * (side effects that already ran are never repeated); exhausted retries dead-letter
 * with the payload state at the point of failure, so replays are surgical.
 */
public class Engine implements AutoCloseable {

    private final Path dataDir;
    private final EventQueue queue;
    private final Journal journal;
    private final DeadLetterStore dlq;
    private final IdempotencyStore idempotency;
    private final StatsTracker stats;
    private final ComponentRegistry registry;
    private final int workerCount;

    private final Map<String, Pipeline> pipelines = new ConcurrentHashMap<>();
    private final List<EngineListener> listeners = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService retryScheduler =
            Executors.newScheduledThreadPool(1, Thread.ofVirtual().name("relay-retry-", 0).factory());
    private volatile boolean running;

    public Engine(Path dataDir, EventQueue queue, Journal journal, DeadLetterStore dlq,
                  IdempotencyStore idempotency, StatsTracker stats, ComponentRegistry registry, int workerCount) {
        this.dataDir = dataDir;
        this.queue = queue;
        this.journal = journal;
        this.dlq = dlq;
        this.idempotency = idempotency;
        this.stats = stats;
        this.registry = registry;
        this.workerCount = workerCount;
    }

    // --- wiring ---

    public void addListener(EngineListener l) {
        listeners.add(l);
    }

    public Journal journal() {
        return journal;
    }

    public DeadLetterStore dlq() {
        return dlq;
    }

    public EventQueue queue() {
        return queue;
    }

    public StatsTracker stats() {
        return stats;
    }

    public ComponentRegistry registry() {
        return registry;
    }

    public Path dataDir() {
        return dataDir;
    }

    public Map<String, Pipeline> pipelines() {
        return Map.copyOf(pipelines);
    }

    // --- pipeline lifecycle ---

    /** Parses, validates, compiles and (re)starts a pipeline. Replaces any previous version. */
    public synchronized Pipeline register(String yaml) {
        PipelineDef def = PipelineParser.parse(yaml);
        Pipeline pipeline = Pipeline.compile(def, yaml, registry);
        Pipeline old = pipelines.put(def.id, pipeline);
        if (old != null) {
            old.source.close();
        }
        if (running) {
            startSource(pipeline);
        }
        return pipeline;
    }

    public synchronized void start() {
        running = true;
        pipelines.values().forEach(this::startSource);
        for (int i = 0; i < workerCount; i++) {
            Thread.ofVirtual().name("relay-worker-" + i).start(this::workLoop);
        }
    }

    private void startSource(Pipeline p) {
        p.source.start((payload, key) -> ingest(p.def.id, payload, key, false));
    }

    // --- ingestion ---

    /** Entry point for all events (sources, HTTP ingest, full replays). Returns the event id. */
    public String ingest(String pipelineId, Map<String, Object> payload, String idempotencyKey, boolean replay) {
        Pipeline p = pipelines.get(pipelineId);
        if (p == null) {
            throw new NoSuchElementException("unknown pipeline: " + pipelineId);
        }
        String eventId = newId();
        Event event = new Event(eventId, pipelineId, p.def.source.type, idempotencyKey,
                System.currentTimeMillis(), replay, payload);

        if (!replay && idempotencyKey != null && !idempotency.firstSeen(pipelineId, idempotencyKey)) {
            journal.onReceived(event, null);
            journal.onTerminal(eventId, EventStatus.DUPLICATE, "duplicate idempotency key: " + idempotencyKey);
            listeners.forEach(l -> l.onIngest(pipelineId, eventId, true));
            return eventId;
        }

        journal.onReceived(event, null);
        stats.hit(pipelineId, "source", StatsTracker.OK);
        listeners.forEach(l -> l.onIngest(pipelineId, eventId, false));
        queue.push(WorkItem.initial(event));
        return eventId;
    }

    // --- processing ---

    private void workLoop() {
        while (running) {
            try {
                WorkItem item = queue.poll(500);
                if (item != null) {
                    process(item);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                System.err.println("[relay] worker error: " + e);
            }
        }
    }

    void process(WorkItem item) {
        Event event = item.event();
        Pipeline p = pipelines.get(event.pipelineId());
        if (p == null) {
            journal.onTerminal(event.id(), EventStatus.DEAD, "pipeline no longer exists: " + event.pipelineId());
            return;
        }
        ExecContext ctx = new ExecContext(event, item.payload(), item.meta(), false, dataDir, null);
        List<Pipeline.Node> nodes = p.nodes;

        for (int i = item.resumeAt(); i < nodes.size(); i++) {
            Pipeline.Node node = nodes.get(i);
            int attempt = (i == item.resumeAt()) ? item.attempt() : 1;
            String from = p.predecessorOf(i);
            listeners.forEach(l -> l.onTransit(event.pipelineId(), from, node.id(), event.id()));

            Map<String, Object> payloadBefore = Json.deepCopy(ctx.payload);
            Map<String, Object> metaBefore = Json.deepCopy(ctx.meta);
            long t0 = System.nanoTime();
            try {
                if (node.def().when != null && !ctx.evalBool(node.def().when)) {
                    journal.onStep(event.id(), result(node, attempt, StepResult.SKIPPED, t0,
                            ctx.payload, "guard '" + node.def().when + "' was false", null, null));
                    stats.hit(event.pipelineId(), node.id(), StatsTracker.OK);
                    continue;
                }
                String status;
                String detail;
                String route = null;
                if (node.sink()) {
                    detail = node.sinkImpl().apply(ctx);
                    status = StepResult.OK;
                } else {
                    var out = node.step().apply(ctx);
                    if (out.filtered()) {
                        journal.onStep(event.id(), result(node, attempt, StepResult.FILTERED, t0,
                                ctx.payload, out.detail(), null, null));
                        journal.onTerminal(event.id(), EventStatus.FILTERED, null);
                        stats.hit(event.pipelineId(), node.id(), StatsTracker.FILTERED);
                        listeners.forEach(l -> l.onTerminal(event.pipelineId(), event.id(),
                                EventStatus.FILTERED.name()));
                        return;
                    }
                    detail = out.detail();
                    route = out.route();
                    status = StepResult.OK;
                }
                journal.onStep(event.id(), result(node, attempt, status, t0, ctx.payload, detail, null, route));
                stats.hit(event.pipelineId(), node.id(), StatsTracker.OK);
            } catch (Exception e) {
                handleFailure(p, item, i, attempt, payloadBefore, metaBefore, t0, e);
                return;
            }
        }
        journal.onTerminal(event.id(), EventStatus.COMPLETED, null);
        listeners.forEach(l -> l.onTerminal(event.pipelineId(), event.id(), EventStatus.COMPLETED.name()));
    }

    private void handleFailure(Pipeline p, WorkItem item, int nodeIndex, int attempt,
                               Map<String, Object> payloadBefore, Map<String, Object> metaBefore,
                               long t0, Exception e) {
        Event event = item.event();
        Pipeline.Node node = p.nodes.get(nodeIndex);
        RetryPolicy retry = node.def().retryOrDefault();
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();

        if (attempt < retry.maxAttempts) {
            long delay = retry.delayFor(attempt);
            journal.onStep(event.id(), result(node, attempt, StepResult.RETRY, t0, payloadBefore,
                    "retry " + (attempt + 1) + "/" + retry.maxAttempts + " in " + delay + " ms", error, null));
            stats.hit(event.pipelineId(), node.id(), StatsTracker.RETRY);
            WorkItem retryItem = new WorkItem(event, nodeIndex, attempt + 1, payloadBefore, metaBefore);
            retryScheduler.schedule(() -> {
                try {
                    queue.push(retryItem);
                } catch (Exception ex) {
                    System.err.println("[relay] failed to re-enqueue retry: " + ex);
                }
            }, delay, TimeUnit.MILLISECONDS);
        } else {
            journal.onStep(event.id(), result(node, attempt, StepResult.FAILED, t0, payloadBefore,
                    "attempts exhausted (" + retry.maxAttempts + ")", error, null));
            DeadLetter dl = dlq.add(event, nodeIndex, node.id(), attempt, error, payloadBefore, metaBefore);
            journal.onTerminal(event.id(), EventStatus.DEAD, error + " @ " + node.id());
            stats.hit(event.pipelineId(), node.id(), StatsTracker.ERROR);
            listeners.forEach(l -> {
                l.onDeadLetter(dl);
                l.onTerminal(event.pipelineId(), event.id(), EventStatus.DEAD.name());
            });
        }
    }

    private static StepResult result(Pipeline.Node node, int attempt, String status, long t0,
                                     Map<String, Object> payload, String detail, String error, String route) {
        return new StepResult(node.id(), node.def().type, node.sink() ? "sink" : "step", attempt, status,
                (System.nanoTime() - t0) / 1_000_000, Json.deepCopy(payload), detail, error, route,
                System.currentTimeMillis());
    }

    // --- replays ---

    /** Re-enqueues a dead letter AT its failed node, with the payload it died with. */
    public String replayDeadLetter(String deadLetterId) {
        DeadLetter dl = dlq.get(deadLetterId);
        if (dl == null) {
            throw new NoSuchElementException("unknown dead letter: " + deadLetterId);
        }
        Event orig = dl.event;
        Event replay = new Event(orig.id() + "~r" + newId().substring(0, 4), orig.pipelineId(),
                orig.sourceType(), orig.idempotencyKey(), System.currentTimeMillis(), true, orig.payload());
        journal.onReceived(replay, dl.nodeId);
        dlq.markReplayed(deadLetterId);
        queue.push(new WorkItem(replay, dl.nodeIndex, 1, Json.deepCopy(dl.payload), Json.deepCopy(dl.meta)));
        return replay.id();
    }

    /** Re-runs a journaled event through the whole live pipeline (idempotency bypassed). */
    public String replayEvent(String eventId) {
        ExecutionRecord r = journal.find(eventId);
        if (r == null) {
            throw new NoSuchElementException("unknown event: " + eventId);
        }
        return ingest(r.pipelineId, Json.deepCopy(r.payload), r.idempotencyKey, true);
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    @Override
    public synchronized void close() {
        running = false;
        pipelines.values().forEach(p -> p.source.close());
        retryScheduler.shutdownNow();
        queue.close();
        journal.close();
    }
}
