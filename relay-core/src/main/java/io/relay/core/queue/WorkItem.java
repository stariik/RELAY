package io.relay.core.queue;

import io.relay.core.model.Event;
import io.relay.core.util.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One unit of work on the queue: an event plus where to resume. {@code resumeAt}
 * points into the pipeline's node list (steps then sinks), so retries and
 * dead-letter replays re-enter exactly at the failed node instead of re-running
 * side effects that already happened.
 */
public record WorkItem(
        Event event,
        int resumeAt,
        int attempt,
        Map<String, Object> payload,
        Map<String, Object> meta) {

    public static WorkItem initial(Event e) {
        return new WorkItem(e, 0, 1, Json.deepCopy(e.payload()), new LinkedHashMap<>());
    }
}
