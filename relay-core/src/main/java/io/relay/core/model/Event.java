package io.relay.core.model;

import java.util.Map;

/**
 * An immutable event as it entered the engine. The payload here is the ORIGINAL payload;
 * the mutable payload that flows through steps lives on {@link io.relay.core.queue.WorkItem}.
 */
public record Event(
        String id,
        String pipelineId,
        String sourceType,
        String idempotencyKey,
        long ts,
        boolean replay,
        Map<String, Object> payload) {
}
