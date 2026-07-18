package io.relay.core.engine;

import io.relay.core.TestSupport;
import io.relay.core.model.EventStatus;
import io.relay.core.model.ExecutionRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static io.relay.core.TestSupport.await;
import static org.junit.jupiter.api.Assertions.assertEquals;

class IdempotencyTest {

    @TempDir
    Path dir;

    private static final String PIPELINE = """
            id: idem-pipe
            source: { type: http }
            steps:
              - id: pass
                type: transform
                set: { payload.seen: "true" }
            sinks:
              - id: out
                type: append-log
                path: %s
                line: "event ${payload.n}"
            """;

    @Test
    void duplicateKeysAreDroppedEvenAcrossRestart() throws Exception {
        Path log = dir.resolve("out/idem.log");
        String yaml = PIPELINE.formatted("\"" + log.toString().replace("\\", "/") + "\"");

        Engine engine = TestSupport.newEngine(dir);
        engine.register(yaml);
        engine.start();

        String first = engine.ingest("idem-pipe", Map.of("n", 1), "same-key", false);
        await(() -> EventStatus.COMPLETED.name().equals(status(engine, first)), 5000, "first event");

        String second = engine.ingest("idem-pipe", Map.of("n", 2), "same-key", false);
        assertEquals(EventStatus.DUPLICATE.name(), status(engine, second), "second delivery is a duplicate");

        engine.close();

        // restart on the same data dir: the seen-set must survive
        Engine restarted = TestSupport.newEngine(dir);
        restarted.register(yaml);
        restarted.start();
        String third = restarted.ingest("idem-pipe", Map.of("n", 3), "same-key", false);
        assertEquals(EventStatus.DUPLICATE.name(), status(restarted, third), "duplicate across restart");

        // replay flag bypasses idempotency deliberately
        String replayed = restarted.ingest("idem-pipe", Map.of("n", 4), "same-key", true);
        await(() -> EventStatus.COMPLETED.name().equals(status(restarted, replayed)), 5000, "replay bypass");
        restarted.close();

        assertEquals(2, Files.readAllLines(log).size(), "only first delivery and explicit replay ran");
    }

    private static String status(Engine e, String eventId) {
        ExecutionRecord r = e.journal().find(eventId);
        return r == null ? "?" : r.status;
    }
}
