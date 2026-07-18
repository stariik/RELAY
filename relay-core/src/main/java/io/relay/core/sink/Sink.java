package io.relay.core.sink;

import io.relay.core.engine.ExecContext;

/**
 * A pipeline sink: performs a side effect and returns a human-readable description
 * of what it did. In dry-run mode it must describe the action WITHOUT performing it.
 */
public interface Sink {

    String apply(ExecContext ctx) throws Exception;
}
