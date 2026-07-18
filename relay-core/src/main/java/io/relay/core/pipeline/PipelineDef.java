package io.relay.core.pipeline;

import java.util.ArrayList;
import java.util.List;

/** A pipeline as declared in YAML: one source, ordered steps, ordered sinks. */
public class PipelineDef {

    public String id;
    public String name;
    public String description;
    public NodeDef source;
    public List<NodeDef> steps = new ArrayList<>();
    public List<NodeDef> sinks = new ArrayList<>();
}
