package io.relay.core.engine;

import io.relay.core.dlq.DeadLetter;

/** Callbacks the server bridges onto the SSE stream for live UI updates. */
public interface EngineListener {

    default void onIngest(String pipelineId, String eventId, boolean duplicate) {
    }

    /** An event moved from one node to the next (drives the flow-graph animation). */
    default void onTransit(String pipelineId, String fromNode, String toNode, String eventId) {
    }

    default void onTerminal(String pipelineId, String eventId, String status) {
    }

    default void onDeadLetter(DeadLetter dl) {
    }
}
