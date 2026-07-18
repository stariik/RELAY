package io.relay.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Everything the engine knows about one event's trip through a pipeline. */
public class ExecutionRecord {

    public String eventId;
    public String pipelineId;
    public String sourceType;
    public String idempotencyKey;
    public long ts;
    public boolean replay;
    public Map<String, Object> payload;
    public String status = EventStatus.RECEIVED.name();
    public List<StepResult> steps = new ArrayList<>();
    public Long finishedAt;
    public String error;
    public boolean dryRun;
    /** Node id this execution resumed from (dead-letter replays), null for full runs. */
    public String resumedFrom;

    public ExecutionRecord() {
    }

    public static ExecutionRecord of(Event e) {
        ExecutionRecord r = new ExecutionRecord();
        r.eventId = e.id();
        r.pipelineId = e.pipelineId();
        r.sourceType = e.sourceType();
        r.idempotencyKey = e.idempotencyKey();
        r.ts = e.ts();
        r.replay = e.replay();
        r.payload = e.payload();
        return r;
    }

    /** Last recorded result for a node id (highest attempt wins), or null. */
    public StepResult lastResultFor(String nodeId) {
        StepResult found = null;
        for (StepResult s : steps) {
            if (s.nodeId().equals(nodeId)) {
                found = s;
            }
        }
        return found;
    }
}
