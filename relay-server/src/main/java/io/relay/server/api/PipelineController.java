package io.relay.server.api;

import io.relay.core.engine.Engine;
import io.relay.core.engine.Pipeline;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineDef;
import io.relay.core.pipeline.PipelineParser;
import io.relay.core.pipeline.PipelineValidationException;
import io.relay.server.config.RelayProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/pipelines")
public class PipelineController {

    public record PipelineView(String id, String name, String description, String sourceType,
                               NodeDef source, List<NodeDef> steps, List<NodeDef> sinks, String yaml) {

        static PipelineView of(Pipeline p) {
            PipelineDef d = p.def;
            return new PipelineView(d.id, d.name, d.description, d.source.type,
                    d.source, d.steps, d.sinks, p.yaml);
        }
    }

    private final Engine engine;
    private final Path pipelinesDir;

    public PipelineController(Engine engine, RelayProperties props) {
        this.engine = engine;
        this.pipelinesDir = Path.of(props.getPipelinesDir());
    }

    @GetMapping
    public List<PipelineView> list() {
        return engine.pipelines().values().stream()
                .sorted(Comparator.comparing(p -> p.def.id))
                .map(PipelineView::of)
                .toList();
    }

    /**
     * Updates a pipeline definition: validates, hot-swaps it in the engine, and
     * persists the YAML file. This is the "apply" half of the time travel flow.
     */
    @PutMapping("/{id}")
    public PipelineView update(@PathVariable String id, @RequestBody Map<String, String> body) {
        String yaml = body.get("yaml");
        PipelineDef def = PipelineParser.parse(yaml);
        if (!id.equals(def.id)) {
            throw new PipelineValidationException(
                    "pipeline id in YAML ('" + def.id + "') must match the path id ('" + id + "')");
        }
        Pipeline updated = engine.register(yaml);
        try {
            Files.createDirectories(pipelinesDir);
            Files.writeString(pipelinesDir.resolve(id + ".yaml"), yaml);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return PipelineView.of(updated);
    }
}
