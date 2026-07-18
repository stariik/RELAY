package io.relay.core.engine;

import io.relay.core.expr.Expressions;
import io.relay.core.model.Event;
import io.relay.core.model.StepResult;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;

/**
 * Mutable execution state handed to steps and sinks. In dry-run mode nodes must
 * not touch the outside world; {@link #originalLookup} gives time-travel replays
 * access to the recorded results of the original run (e.g. captured HTTP responses).
 */
public final class ExecContext {

    public final Event event;
    public Map<String, Object> payload;
    public Map<String, Object> meta;
    public final boolean dryRun;
    public final Path dataDir;
    public final Function<String, StepResult> originalLookup;

    public ExecContext(Event event, Map<String, Object> payload, Map<String, Object> meta,
                       boolean dryRun, Path dataDir, Function<String, StepResult> originalLookup) {
        this.event = event;
        this.payload = payload;
        this.meta = meta;
        this.dryRun = dryRun;
        this.dataDir = dataDir;
        this.originalLookup = originalLookup;
    }

    public Map<String, Object> exprRoot() {
        return Expressions.rootFor(event, payload, meta);
    }

    public Object eval(String expr) {
        return Expressions.eval(expr, exprRoot());
    }

    public boolean evalBool(String expr) {
        return Expressions.evalBool(expr, exprRoot());
    }

    public String interpolate(String template) {
        return Expressions.interpolate(template, exprRoot());
    }
}
