package io.relay.core.step;

import io.relay.core.engine.ExecContext;

/**
 * A pipeline step. Mutates {@code ctx.payload}/{@code ctx.meta} and returns an outcome;
 * failures are signalled by throwing, which triggers the node's retry policy.
 */
public interface Step {

    StepOut apply(ExecContext ctx) throws Exception;
}
