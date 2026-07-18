package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.expr.Expressions;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineValidationException;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Routes the event: the first case whose {@code when} matches (a case without
 * {@code when} always matches) applies its {@code set} assignments and names the
 * route. Downstream nodes act on the route via {@code when} guards or templates.
 */
public class BranchStep implements Step {

    private record Case(String when, String route, Map<String, String> set) {}

    private final List<Case> cases = new ArrayList<>();

    public BranchStep(NodeDef def) {
        List<Map<String, Object>> raw = Cfg.listOfMaps(def, "cases");
        if (raw.isEmpty()) {
            throw new PipelineValidationException("branch node '" + def.id + "' requires non-empty 'cases'");
        }
        int i = 0;
        for (Map<String, Object> c : raw) {
            i++;
            String when = c.get("when") == null ? null : String.valueOf(c.get("when"));
            String route = c.get("route") == null ? "case-" + i : String.valueOf(c.get("route"));
            Map<String, String> set = new LinkedHashMap<>();
            if (c.get("set") instanceof Map<?, ?> m) {
                m.forEach((k, v) -> set.put(String.valueOf(k), String.valueOf(v)));
            }
            cases.add(new Case(when, route, set));
        }
    }

    @Override
    public StepOut apply(ExecContext ctx) {
        for (Case c : cases) {
            if (c.when() == null || ctx.evalBool(c.when())) {
                Map<String, Object> root = ctx.exprRoot();
                for (Map.Entry<String, String> e : c.set().entrySet()) {
                    Expressions.setPath(root, e.getKey(), Expressions.eval(e.getValue(), root));
                }
                return StepOut.ok("routed to '" + c.route() + "'", c.route());
            }
        }
        return StepOut.ok("no case matched", "default");
    }
}
