package io.relay.core.pipeline;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One node of a pipeline (source, step, or sink) as declared in YAML.
 * Known keys map to fields; every other key lands in {@link #config} so node
 * implementations can define their own options without parser changes.
 */
public class NodeDef {

    public String id;
    public String type;
    /** Optional guard expression: node is skipped when it evaluates false. */
    public String when;
    public RetryPolicy retry;
    public Map<String, Object> config = new LinkedHashMap<>();

    @JsonAnySetter
    public void putConfig(String key, Object value) {
        config.put(key, value);
    }

    public RetryPolicy retryOrDefault() {
        return retry != null ? retry : RetryPolicy.DEFAULT;
    }
}
