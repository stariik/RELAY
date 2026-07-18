package io.relay.core.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PipelineParserTest {

    @Test
    void parsesFullPipelineWithConfigPassthrough() {
        PipelineDef def = PipelineParser.parse("""
                id: demo
                name: "Demo Pipe"
                source:
                  type: file-watch
                  dir: data/inbox
                  pattern: "*.png"
                steps:
                  - id: only-big
                    type: filter
                    expr: "payload.sizeBytes > 100"
                    retry: { maxAttempts: 7, backoffMs: 50 }
                sinks:
                  - type: append-log
                    path: out.log
                """);
        assertEquals("demo", def.id);
        assertEquals("data/inbox", def.source.config.get("dir"));
        assertEquals("*.png", def.source.config.get("pattern"));
        assertEquals(7, def.steps.get(0).retry.maxAttempts);
        assertEquals(50, def.steps.get(0).retry.backoffMs);
        assertEquals("append-log-1", def.sinks.get(0).id, "missing ids are auto-assigned");
    }

    @Test
    void rejectsBrokenDefinitions() {
        assertThrows(PipelineValidationException.class, () -> PipelineParser.parse(""));
        assertThrows(PipelineValidationException.class, () -> PipelineParser.parse("id: x"));
        assertThrows(PipelineValidationException.class, () -> PipelineParser.parse("""
                id: "bad id!"
                source: { type: http }
                sinks: [ { type: append-log, path: x } ]
                """));
        PipelineValidationException dup = assertThrows(PipelineValidationException.class,
                () -> PipelineParser.parse("""
                        id: dup
                        source: { type: http }
                        steps:
                          - { id: a, type: filter, expr: "true" }
                          - { id: a, type: filter, expr: "true" }
                        """));
        assertTrue(dup.getMessage().contains("duplicate node id"));
    }
}
