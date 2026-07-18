package io.relay.core.source;

import java.util.Map;

@FunctionalInterface
public interface SourceListener {

    void emit(Map<String, Object> payload, String idempotencyKey);
}
