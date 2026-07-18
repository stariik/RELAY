package io.relay.core.pipeline;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Parses and validates pipeline YAML into a {@link PipelineDef}. */
public final class PipelineParser {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private PipelineParser() {}

    public static PipelineDef parse(String yaml) {
        if (yaml == null || yaml.isBlank()) {
            throw new PipelineValidationException("pipeline YAML is empty");
        }
        PipelineDef def;
        try {
            def = YAML.readValue(yaml, PipelineDef.class);
        } catch (Exception e) {
            throw new PipelineValidationException("YAML parse error: " + rootMessage(e));
        }
        validate(def);
        return def;
    }

    static void validate(PipelineDef def) {
        require(def != null, "pipeline definition is empty");
        require(def.id != null && def.id.matches("[a-zA-Z0-9][a-zA-Z0-9_-]*"),
                "pipeline 'id' is required (letters, digits, dashes)");
        if (def.name == null) {
            def.name = def.id;
        }
        require(def.source != null && def.source.type != null, "pipeline 'source' with a 'type' is required");
        if (def.source.id == null) {
            def.source.id = "source";
        }
        require(!def.steps.isEmpty() || !def.sinks.isEmpty(), "pipeline needs at least one step or sink");

        Set<String> ids = new HashSet<>();
        ids.add("source");
        assignIds(def.steps, ids);
        assignIds(def.sinks, ids);
    }

    private static void assignIds(List<NodeDef> nodes, Set<String> ids) {
        int i = 0;
        for (NodeDef n : nodes) {
            require(n.type != null, "every node needs a 'type'");
            i++;
            if (n.id == null) {
                n.id = n.type + "-" + i;
            }
            require(!n.id.equals("source"), "node id 'source' is reserved");
            require(ids.add(n.id), "duplicate node id: " + n.id);
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new PipelineValidationException(message);
        }
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String m = t.getMessage();
        return m == null ? t.getClass().getSimpleName() : m.lines().findFirst().orElse(m);
    }
}
