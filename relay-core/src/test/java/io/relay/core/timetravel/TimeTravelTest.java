package io.relay.core.timetravel;

import io.relay.core.TestSupport;
import io.relay.core.engine.Engine;
import io.relay.core.journal.Journal;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import io.relay.core.model.StepResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static io.relay.core.TestSupport.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimeTravelTest {

    @TempDir
    Path dir;

    @Test
    void dryRunReplaysHistoryThroughEditedPipelineWithoutSideEffects() throws Exception {
        Path v1File = dir.resolve("out/v1.txt");
        Path v2File = dir.resolve("out/v2.txt");
        String v1Yaml = """
                id: tt-pipe
                source: { type: http }
                steps:
                  - id: label
                    type: transform
                    set: { payload.label: "'v1:' + payload.word" }
                sinks:
                  - id: out
                    type: write-file
                    path: %s
                    content: "${payload.label}"
                """.formatted(q(v1File));

        Engine engine = TestSupport.newEngine(dir);
        engine.register(v1Yaml);
        engine.start();
        String eventId = engine.ingest("tt-pipe", Map.of("word", "hello"), "tt-1", false);
        await(() -> {
            ExecutionRecord r = engine.journal().find(eventId);
            return r != null && r.status.equals(EventStatus.COMPLETED.name());
        }, 5000, "original run");
        assertEquals("v1:hello", Files.readString(v1File));

        // edit the pipeline: different label logic, extra uppercase step, different target file
        String v2Yaml = """
                id: tt-pipe
                source: { type: http }
                steps:
                  - id: label
                    type: transform
                    set: { payload.label: "'v2:' + payload.word" }
                  - id: shout
                    type: transform
                    set: { payload.label: "payload.label.toUpperCase()" }
                sinks:
                  - id: out
                    type: write-file
                    path: %s
                    content: "${payload.label}"
                """.formatted(q(v2File));

        TimeTravelService tt = new TimeTravelService(engine.journal(), engine.registry(), dir);
        TimeTravelService.Result result = tt.dryRun(eventId, v2Yaml);
        engine.close();

        // original record untouched
        assertEquals(EventStatus.COMPLETED.name(), result.original().status);
        assertEquals("v1:hello", valueAt(result.original(), "label", "label"));

        // modified run reflects the edited pipeline
        assertTrue(result.modified().dryRun);
        assertEquals(EventStatus.COMPLETED.name(), result.modified().status);
        assertEquals("V2:HELLO", valueAt(result.modified(), "shout", "label"));
        StepResult sink = result.modified().lastResultFor("out");
        assertNotNull(sink);
        assertTrue(sink.detail().startsWith("would write"), "sink described, not executed: " + sink.detail());

        // and the dry run truly had no side effects
        assertFalse(Files.exists(v2File), "dry-run must not write files");
        assertEquals("v1:hello", Files.readString(v1File), "original output untouched");
    }

    @Test
    void journaledEventsSurviveRestartAndRemainReplayable() {
        String yaml = """
                id: tt-pipe2
                source: { type: http }
                steps:
                  - id: label
                    type: transform
                    set: { payload.label: "'x:' + payload.word" }
                sinks:
                  - id: out
                    type: append-log
                    path: %s
                    line: "${payload.label}"
                """.formatted(q(dir.resolve("out/restart.log")));

        Engine engine = TestSupport.newEngine(dir);
        engine.register(yaml);
        engine.start();
        String eventId = engine.ingest("tt-pipe2", Map.of("word", "persist"), "tt-2", false);
        await(() -> {
            ExecutionRecord r = engine.journal().find(eventId);
            return r != null && r.status.equals(EventStatus.COMPLETED.name());
        }, 5000, "event to complete");
        engine.close();

        // a fresh Journal instance on the same data dir must reconstruct the event...
        Journal reloaded = new Journal(dir);
        ExecutionRecord record = reloaded.find(eventId);
        assertNotNull(record, "event reconstructed from journal files");
        assertEquals("persist", record.payload.get("word"));
        assertEquals(EventStatus.COMPLETED.name(), record.status);

        // ...well enough for time travel to replay it
        TimeTravelService tt = new TimeTravelService(reloaded,
                io.relay.core.engine.ComponentRegistry.withDefaults(), dir);
        TimeTravelService.Result result = tt.dryRun(eventId, yaml.replace("'x:'", "'y:'"));
        assertEquals("y:persist", valueAt(result.modified(), "label", "label"));
        reloaded.close();
    }

    private static Object valueAt(ExecutionRecord r, String nodeId, String payloadKey) {
        StepResult s = r.lastResultFor(nodeId);
        assertNotNull(s, "expected a result for node " + nodeId);
        return s.payloadAfter().get(payloadKey);
    }

    private static String q(Path p) {
        return "\"" + p.toString().replace("\\", "/") + "\"";
    }
}
