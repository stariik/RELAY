package io.relay.core.sink.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineValidationException;
import io.relay.core.sink.Sink;
import io.relay.core.step.Cfg;
import io.relay.core.util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Writes a file at a templated path: either rendered {@code content}, or a byte-for-byte
 * copy of the file named by the {@code copyFrom} expression (default content: payload JSON).
 */
public class WriteFileSink implements Sink {

    private final String pathTemplate;
    private final String contentTemplate;
    private final String copyFrom;

    public WriteFileSink(NodeDef def) {
        this.pathTemplate = Cfg.req(def, "path");
        this.contentTemplate = Cfg.str(def, "content", null);
        this.copyFrom = Cfg.str(def, "copyFrom", null);
        if (contentTemplate != null && copyFrom != null) {
            throw new PipelineValidationException(
                    "write-file '" + def.id + "': use either 'content' or 'copyFrom', not both");
        }
    }

    @Override
    public String apply(ExecContext ctx) throws Exception {
        Path target = Path.of(ctx.interpolate(pathTemplate));
        if (copyFrom != null) {
            Path src = Path.of(String.valueOf(ctx.eval(copyFrom)));
            long size = Files.size(src);
            if (ctx.dryRun) {
                return "would copy " + src + " -> " + target + " (" + size + " B)";
            }
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
            return "copied " + src + " -> " + target + " (" + size + " B)";
        }
        String content = contentTemplate != null ? ctx.interpolate(contentTemplate) : Json.pretty(ctx.payload);
        int size = content.getBytes(StandardCharsets.UTF_8).length;
        if (ctx.dryRun) {
            return "would write " + target + " (" + size + " B)";
        }
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.writeString(target, content);
        return "wrote " + target + " (" + size + " B)";
    }
}
