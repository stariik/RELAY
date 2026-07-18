package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

/**
 * Pauses the event. Workers are virtual threads, so sleeping here is cheap and
 * does not stall other events. Capped at 60s to keep a typo from parking an event.
 */
public class DelayStep implements Step {

    private static final long MAX_MS = 60_000;

    private final long ms;

    public DelayStep(NodeDef def) {
        String every = Cfg.str(def, "for", null);
        this.ms = every != null ? Cfg.duration(every, 1000) : Cfg.lng(def, "ms", 1000);
    }

    @Override
    public StepOut apply(ExecContext ctx) throws InterruptedException {
        long effective = Math.min(ms, MAX_MS);
        if (ctx.dryRun) {
            return StepOut.ok("dry-run: would delay " + effective + " ms");
        }
        Thread.sleep(effective);
        return StepOut.ok("delayed " + effective + " ms");
    }
}
