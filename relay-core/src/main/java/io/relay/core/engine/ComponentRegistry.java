package io.relay.core.engine;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineValidationException;
import io.relay.core.sink.Sink;
import io.relay.core.sink.impl.AppendLogSink;
import io.relay.core.sink.impl.WebhookSink;
import io.relay.core.sink.impl.WriteFileSink;
import io.relay.core.source.CronSource;
import io.relay.core.source.FileWatchSource;
import io.relay.core.source.HttpSource;
import io.relay.core.source.RssPollSource;
import io.relay.core.source.Source;
import io.relay.core.step.Step;
import io.relay.core.step.impl.BranchStep;
import io.relay.core.step.impl.DelayStep;
import io.relay.core.step.impl.FilterStep;
import io.relay.core.step.impl.HttpCallStep;
import io.relay.core.step.impl.ImageResizeStep;
import io.relay.core.step.impl.TransformStep;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The single extension point: adding a source/step/sink type is one
 * {@code register*} call with a constructor reference.
 */
public class ComponentRegistry {

    private final Map<String, Function<NodeDef, Source>> sources = new ConcurrentHashMap<>();
    private final Map<String, Function<NodeDef, Step>> steps = new ConcurrentHashMap<>();
    private final Map<String, Function<NodeDef, Sink>> sinks = new ConcurrentHashMap<>();

    public static ComponentRegistry withDefaults() {
        ComponentRegistry r = new ComponentRegistry();
        r.registerSource("file-watch", FileWatchSource::new);
        r.registerSource("cron", CronSource::new);
        r.registerSource("rss", RssPollSource::new);
        r.registerSource("http", HttpSource::new);
        r.registerStep("filter", FilterStep::new);
        r.registerStep("transform", TransformStep::new);
        r.registerStep("branch", BranchStep::new);
        r.registerStep("delay", DelayStep::new);
        r.registerStep("http-call", HttpCallStep::new);
        r.registerStep("image-resize", ImageResizeStep::new);
        r.registerSink("write-file", WriteFileSink::new);
        r.registerSink("append-log", AppendLogSink::new);
        r.registerSink("webhook", WebhookSink::new);
        return r;
    }

    public void registerSource(String type, Function<NodeDef, Source> factory) {
        sources.put(type, factory);
    }

    public void registerStep(String type, Function<NodeDef, Step> factory) {
        steps.put(type, factory);
    }

    public void registerSink(String type, Function<NodeDef, Sink> factory) {
        sinks.put(type, factory);
    }

    public Source buildSource(NodeDef def) {
        return build(sources, def, "source");
    }

    public Step buildStep(NodeDef def) {
        return build(steps, def, "step");
    }

    public Sink buildSink(NodeDef def) {
        return build(sinks, def, "sink");
    }

    private static <T> T build(Map<String, Function<NodeDef, T>> registry, NodeDef def, String kind) {
        Function<NodeDef, T> factory = registry.get(def.type);
        if (factory == null) {
            throw new PipelineValidationException("unknown " + kind + " type '" + def.type
                    + "' (known: " + String.join(", ", registry.keySet().stream().sorted().toList()) + ")");
        }
        return factory.apply(def);
    }
}
