package io.relay.core;

import io.relay.core.dlq.DeadLetterStore;
import io.relay.core.engine.ComponentRegistry;
import io.relay.core.engine.Engine;
import io.relay.core.engine.StatsTracker;
import io.relay.core.idempotency.IdempotencyStore;
import io.relay.core.journal.Journal;
import io.relay.core.queue.InMemoryEventQueue;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.fail;

public final class TestSupport {

    private TestSupport() {}

    /** A step that fails its first N applications, then succeeds — deterministic retry fuel. */
    public static final class FailNTimesStep implements Step {

        public static final Map<String, AtomicInteger> COUNTERS = new ConcurrentHashMap<>();

        private final String key;
        private final int times;

        public FailNTimesStep(io.relay.core.pipeline.NodeDef def) {
            this.key = io.relay.core.step.Cfg.req(def, "key");
            this.times = io.relay.core.step.Cfg.integer(def, "times", 1);
        }

        @Override
        public StepOut apply(io.relay.core.engine.ExecContext ctx) {
            int n = COUNTERS.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
            if (n <= times) {
                throw new IllegalStateException("boom #" + n);
            }
            return StepOut.ok("survived after " + n + " calls");
        }
    }

    public static Engine newEngine(Path dataDir) {
        ComponentRegistry registry = ComponentRegistry.withDefaults();
        registry.registerStep("fail-n", FailNTimesStep::new);
        return new Engine(dataDir, new InMemoryEventQueue(1000), new Journal(dataDir),
                new DeadLetterStore(dataDir), new IdempotencyStore(dataDir), new StatsTracker(),
                registry, 2);
    }

    public static void await(BooleanSupplier condition, long timeoutMs, String what) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("interrupted while waiting for " + what);
            }
        }
        fail("timed out waiting for " + what);
    }
}
