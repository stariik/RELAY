package io.relay.core.engine;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineDef;
import io.relay.core.sink.Sink;
import io.relay.core.source.Source;
import io.relay.core.step.Step;

import java.util.ArrayList;
import java.util.List;

/**
 * A compiled, runnable pipeline: the source instance plus a flat node list
 * (steps first, then sinks) that {@code WorkItem.resumeAt} indexes into.
 */
public final class Pipeline {

    public record Node(NodeDef def, boolean sink, Step step, Sink sinkImpl) {

        public String id() {
            return def.id;
        }
    }

    public final PipelineDef def;
    public final String yaml;
    public final Source source;
    public final List<Node> nodes;

    private Pipeline(PipelineDef def, String yaml, Source source, List<Node> nodes) {
        this.def = def;
        this.yaml = yaml;
        this.source = source;
        this.nodes = nodes;
    }

    public static Pipeline compile(PipelineDef def, String yaml, ComponentRegistry registry) {
        Source source = registry.buildSource(def.source);
        List<Node> nodes = new ArrayList<>();
        for (NodeDef n : def.steps) {
            nodes.add(new Node(n, false, registry.buildStep(n), null));
        }
        for (NodeDef n : def.sinks) {
            nodes.add(new Node(n, true, null, registry.buildSink(n)));
        }
        return new Pipeline(def, yaml, source, nodes);
    }

    /** The node sinks visually fan out from: the last step, or the source if there are none. */
    public String lastStepId() {
        return def.steps.isEmpty() ? "source" : def.steps.get(def.steps.size() - 1).id;
    }

    /** Visual predecessor of the node at {@code index} (sinks all hang off the last step). */
    public String predecessorOf(int index) {
        Node node = nodes.get(index);
        if (node.sink()) {
            return lastStepId();
        }
        return index == 0 ? "source" : nodes.get(index - 1).id();
    }
}
