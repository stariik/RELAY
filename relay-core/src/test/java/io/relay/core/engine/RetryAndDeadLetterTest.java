package io.relay.core.engine;

import io.relay.core.TestSupport;
import io.relay.core.dlq.DeadLetter;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import io.relay.core.model.StepResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static io.relay.core.TestSupport.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetryAndDeadLetterTest {

    @TempDir
    Path dir;

    Engine engine;

    @BeforeEach
    void setUp() {
        TestSupport.FailNTimesStep.COUNTERS.clear();
        engine = TestSupport.newEngine(dir);
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    @Test
    void stepFailuresRetryWithBackoffThenSucceed() {
        engine.register("""
                id: retry-pipe
                source: { type: http }
                steps:
                  - id: shaky
                    type: fail-n
                    key: retry-test
                    times: 2
                    retry: { maxAttempts: 5, backoffMs: 20, multiplier: 1.0 }
                sinks:
                  - id: out
                    type: append-log
                    path: %s
                    line: "done ${payload.n}"
                """.formatted(yaml(dir.resolve("out/retry.log"))));
        engine.start();

        String eventId = engine.ingest("retry-pipe", Map.of("n", 1), "k-retry-1", false);
        await(() -> statusOf(eventId).equals(EventStatus.COMPLETED.name()), 5000, "event to complete");

        ExecutionRecord record = engine.journal().find(eventId);
        List<StepResult> shaky = record.steps.stream().filter(s -> s.nodeId().equals("shaky")).toList();
        assertEquals(3, shaky.size(), "two retries then success");
        assertEquals(StepResult.RETRY, shaky.get(0).status());
        assertEquals(1, shaky.get(0).attempt());
        assertEquals(StepResult.RETRY, shaky.get(1).status());
        assertEquals(2, shaky.get(1).attempt());
        assertEquals(StepResult.OK, shaky.get(2).status());
        assertEquals(3, shaky.get(2).attempt());
        assertNotNull(shaky.get(0).error());
        assertTrue(Files.exists(dir.resolve("out/retry.log")), "sink ran after retries");
        assertEquals(0, engine.dlq().pendingCount());
    }

    @Test
    void exhaustedRetriesDeadLetterAndReplayResumesAtFailedNode() throws Exception {
        Path log = dir.resolve("out/dlq.log");
        engine.register("""
                id: dlq-pipe
                source: { type: http }
                steps:
                  - id: enrich
                    type: transform
                    set: { payload.stamped: "true" }
                  - id: doomed
                    type: fail-n
                    key: dlq-test
                    times: 2
                    retry: { maxAttempts: 2, backoffMs: 10, multiplier: 1.0 }
                sinks:
                  - id: out
                    type: append-log
                    path: %s
                    line: "arrived stamped=${payload.stamped}"
                """.formatted(yaml(log)));
        engine.start();

        String eventId = engine.ingest("dlq-pipe", Map.of("n", 7), "k-dlq-1", false);
        await(() -> statusOf(eventId).equals(EventStatus.DEAD.name()), 5000, "event to dead-letter");

        List<DeadLetter> letters = engine.dlq().list();
        assertEquals(1, letters.size());
        DeadLetter dl = letters.get(0);
        assertEquals("doomed", dl.nodeId);
        assertEquals(2, dl.attempts);
        assertEquals(true, dl.payload.get("stamped"), "payload at failure includes upstream transform");
        assertFalse(Files.exists(log), "sink must not run for a dead event");

        // counter is now at 2 == times, so the next call succeeds: replay the dead letter
        String replayId = engine.replayDeadLetter(dl.id);
        await(() -> statusOf(replayId).equals(EventStatus.COMPLETED.name()), 5000, "replay to complete");

        ExecutionRecord replay = engine.journal().find(replayId);
        assertEquals("doomed", replay.resumedFrom, "replay resumed at the failed node");
        assertTrue(replay.steps.stream().noneMatch(s -> s.nodeId().equals("enrich")),
                "upstream step must not re-run on resume");
        assertEquals("arrived stamped=true", Files.readAllLines(log).get(0),
                "sink sees the payload state captured at failure");
        assertEquals(DeadLetter.REPLAYED, engine.dlq().get(dl.id).status);
        assertEquals(0, engine.dlq().pendingCount());
    }

    private String statusOf(String eventId) {
        ExecutionRecord r = engine.journal().find(eventId);
        return r == null ? "?" : r.status;
    }

    private static String yaml(Path p) {
        return "\"" + p.toString().replace("\\", "/") + "\"";
    }
}
