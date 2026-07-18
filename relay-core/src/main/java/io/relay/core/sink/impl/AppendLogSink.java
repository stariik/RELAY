package io.relay.core.sink.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.sink.Sink;
import io.relay.core.step.Cfg;
import io.relay.core.util.Json;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Appends one rendered line to a (templated) log file; default line is the payload as JSON. */
public class AppendLogSink implements Sink {

    private final String pathTemplate;
    private final String lineTemplate;

    public AppendLogSink(NodeDef def) {
        this.pathTemplate = Cfg.req(def, "path");
        this.lineTemplate = Cfg.str(def, "line", null);
    }

    @Override
    public String apply(ExecContext ctx) throws Exception {
        Path target = Path.of(ctx.interpolate(pathTemplate));
        String line = lineTemplate != null ? ctx.interpolate(lineTemplate) : Json.write(ctx.payload);
        if (ctx.dryRun) {
            return "would append to " + target + ": " + truncate(line);
        }
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.writeString(target, line + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        return "appended to " + target + ": " + truncate(line);
    }

    private static String truncate(String s) {
        return s.length() > 140 ? s.substring(0, 140) + "..." : s;
    }
}
