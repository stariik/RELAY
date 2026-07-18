package io.relay.core.model;

public enum EventStatus {
    RECEIVED,
    RUNNING,
    RETRYING,
    COMPLETED,
    FILTERED,
    DUPLICATE,
    DEAD
}
