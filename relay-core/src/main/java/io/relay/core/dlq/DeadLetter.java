package io.relay.core.dlq;

import io.relay.core.model.Event;

import java.util.Map;

/** A poisoned event: the node that killed it plus the payload state entering that node. */
public class DeadLetter {

    public static final String DEAD = "DEAD";
    public static final String REPLAYED = "REPLAYED";

    public String id;
    public Event event;
    public int nodeIndex;
    public String nodeId;
    public int attempts;
    public String error;
    /** Payload as it entered the failing node — replays resume from here. */
    public Map<String, Object> payload;
    public Map<String, Object> meta;
    public long ts;
    public String status = DEAD;
}
