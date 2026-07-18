package io.relay.core.timetravel;

import io.relay.core.engine.ComponentRegistry;
import io.relay.core.engine.ExecContext;
import io.relay.core.engine.Pipeline;
import io.relay.core.journal.Journal;
import io.relay.core.model.Event;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import io.relay.core.model.StepResult;
import io.relay.core.pipeline.PipelineDef;
import io.relay.core.pipeline.PipelineParser;
import io.relay.core.util.Json;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * TIME TRAVEL: take any journaled event, run its ORIGINAL payload through an
 * EDITED pipeline definition in dry-run mode, and return both executions for
 * side-by-side diffing.
 *
 * Dry-run guarantees: sinks describe what they would do without doing it, delays
 * are skipped, and http-call steps replay the response captured in the original
 * run instead of touching the network. No journal entries, no idempotency marks,
 * no files, no requests — history is read, never rewritten.
 */
public class TimeTravelService {

    private final Journal journal;
    private final ComponentRegistry registry;
    private final Path dataDir;

    public TimeTravelService(Journal journal, ComponentRegistry registry, Path dataDir) {
        this.journal = journal;
        this.registry = registry;
        this.dataDir = dataDir;
    }

    public record Result(ExecutionRecord original, ExecutionRecord modified) {}

    public Result dryRun(String eventId, String modifiedYaml) {
        ExecutionRecord original = journal.find(eventId);
        if (original == null) {
            throw new NoSuchElementException("event not found in journal: " + eventId);
        }
        PipelineDef def = PipelineParser.parse(modifiedYaml);
        Pipeline pipeline = Pipeline.compile(def, modifiedYaml, registry);
        // the compiled source is never started — time travel only replays the recorded event

        Event event = new Event(eventId, def.id, def.source.type, original.idempotencyKey,
                original.ts, true, original.payload);
        ExecutionRecord modified = ExecutionRecord.of(event);
        modified.dryRun = true;

        ExecContext ctx = new ExecContext(event, Json.deepCopy(original.payload), new LinkedHashMap<>(),
                true, dataDir, original::lastResultFor);

        for (Pipeline.Node node : pipeline.nodes) {
            long t0 = System.nanoTime();
            try {
                if (node.def().when != null && !ctx.evalBool(node.def().when)) {
                    modified.steps.add(result(node, StepResult.SKIPPED, t0, ctx.payload,
                            "guard '" + node.def().when + "' was false", null, null));
                    continue;
                }
                if (node.sink()) {
                    String detail = node.sinkImpl().apply(ctx);
                    modified.steps.add(result(node, StepResult.OK, t0, ctx.payload, detail, null, null));
                } else {
                    var out = node.step().apply(ctx);
                    if (out.filtered()) {
                        modified.steps.add(result(node, StepResult.FILTERED, t0, ctx.payload,
                                out.detail(), null, null));
                        modified.status = EventStatus.FILTERED.name();
                        finish(modified);
                        return new Result(original, modified);
                    }
                    modified.steps.add(result(node, StepResult.OK, t0, ctx.payload,
                            out.detail(), null, out.route()));
                }
            } catch (Exception e) {
                String error = e.getClass().getSimpleName() + ": " + e.getMessage();
                var retry = node.def().retryOrDefault();
                modified.steps.add(result(node, StepResult.FAILED, t0, ctx.payload,
                        "live run would retry up to " + retry.maxAttempts + "x then dead-letter",
                        error, null));
                modified.status = EventStatus.DEAD.name();
                modified.error = error + " @ " + node.id();
                finish(modified);
                return new Result(original, modified);
            }
        }
        modified.status = EventStatus.COMPLETED.name();
        finish(modified);
        return new Result(original, modified);
    }

    private static void finish(ExecutionRecord r) {
        r.finishedAt = System.currentTimeMillis();
    }

    private static StepResult result(Pipeline.Node node, String status, long t0,
                                     Map<String, Object> payload, String detail, String error, String route) {
        return new StepResult(node.id(), node.def().type, node.sink() ? "sink" : "step", 1, status,
                (System.nanoTime() - t0) / 1_000_000, Json.deepCopy(payload), detail, error, route,
                System.currentTimeMillis());
    }
}
