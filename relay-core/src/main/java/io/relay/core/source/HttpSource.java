package io.relay.core.source;

import io.relay.core.pipeline.NodeDef;

/**
 * Marker source: events arrive via the server's POST /api/ingest/{pipelineId}
 * endpoint, which calls {@code Engine.ingest} directly. Nothing to run here.
 */
public class HttpSource implements Source {

    public HttpSource(NodeDef def) {
    }

    @Override
    public void start(SourceListener listener) {
    }

    @Override
    public void close() {
    }
}
