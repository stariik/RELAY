package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

/** Drops the event when the expression evaluates false. */
public class FilterStep implements Step {

    private final String expr;

    public FilterStep(NodeDef def) {
        this.expr = Cfg.req(def, "expr");
    }

    @Override
    public StepOut apply(ExecContext ctx) {
        boolean pass = ctx.evalBool(expr);
        return pass
                ? StepOut.ok("passed: " + expr)
                : StepOut.filter("dropped by filter: " + expr);
    }
}
