package io.relay.core.model;

import java.util.Map;

/** Outcome of one node execution attempt (step or sink), journaled and shown in the UI. */
public record StepResult(
        String nodeId,
        String nodeType,
        String kind,          // "step" | "sink"
        int attempt,
        String status,        // OK | FILTERED | FAILED | RETRY_SCHEDULED | SKIPPED
        long durationMs,
        Map<String, Object> payloadAfter,
        String detail,
        String error,
        String route,
        long ts) {

    public static final String OK = "OK";
    public static final String FILTERED = "FILTERED";
    public static final String FAILED = "FAILED";
    public static final String RETRY = "RETRY_SCHEDULED";
    public static final String SKIPPED = "SKIPPED";
}
