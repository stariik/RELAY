package io.relay.server.api;

import io.relay.core.engine.Engine;
import io.relay.core.model.ExecutionRecord;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/events")
public class EventController {

    public record EventSummary(String eventId, String pipelineId, String sourceType, String status,
                               long ts, Long finishedAt, String error, boolean replay, int stepCount,
                               String key, String resumedFrom) {

        static EventSummary of(ExecutionRecord r) {
            return new EventSummary(r.eventId, r.pipelineId, r.sourceType, r.status, r.ts,
                    r.finishedAt, r.error, r.replay, r.steps.size(), r.idempotencyKey, r.resumedFrom);
        }
    }

    private final Engine engine;

    public EventController(Engine engine) {
        this.engine = engine;
    }

    @GetMapping
    public List<EventSummary> recent(@RequestParam(defaultValue = "100") int limit,
                                     @RequestParam(required = false) String pipeline) {
        return engine.journal().recent(Math.min(limit, 500), pipeline).stream()
                .map(EventSummary::of)
                .toList();
    }

    @GetMapping("/{id}")
    public ExecutionRecord detail(@PathVariable String id) {
        ExecutionRecord r = engine.journal().find(id);
        if (r == null) {
            throw new NoSuchElementException("unknown event: " + id);
        }
        return r;
    }

    /** Full re-run of a journaled event through the current live pipeline. */
    @PostMapping("/{id}/replay")
    public Map<String, String> replay(@PathVariable String id) {
        return Map.of("eventId", engine.replayEvent(id));
    }
}
