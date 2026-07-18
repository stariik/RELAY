package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.expr.Expressions;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Transforms the payload. {@code expr} (optional) replaces the whole payload with the
 * map it evaluates to; {@code set} then applies ordered dot-path assignments, each
 * seeing the results of the previous ones.
 */
public class TransformStep implements Step {

    private final String replaceExpr;
    private final Map<String, String> assignments = new LinkedHashMap<>();

    public TransformStep(NodeDef def) {
        this.replaceExpr = Cfg.str(def, "expr", null);
        Cfg.map(def, "set").forEach((path, expr) -> assignments.put(path, String.valueOf(expr)));
    }

    @Override
    public StepOut apply(ExecContext ctx) {
        if (replaceExpr != null) {
            Object v = ctx.eval(replaceExpr);
            if (!(v instanceof Map)) {
                throw new IllegalStateException("transform 'expr' must produce a map, got "
                        + (v == null ? "null" : v.getClass().getSimpleName()));
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> replaced = new LinkedHashMap<>((Map<String, Object>) v);
            ctx.payload = replaced;
        }
        Map<String, Object> root = ctx.exprRoot();
        for (Map.Entry<String, String> e : assignments.entrySet()) {
            Object v = Expressions.eval(e.getValue(), root);
            Expressions.setPath(root, e.getKey(), v);
        }
        String what = (replaceExpr != null ? "replaced payload" : "")
                + (replaceExpr != null && !assignments.isEmpty() ? "; " : "")
                + (assignments.isEmpty() ? "" : "set " + String.join(", ", assignments.keySet()));
        return StepOut.ok(what.isEmpty() ? "no-op transform" : what);
    }
}
