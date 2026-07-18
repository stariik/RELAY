package io.relay.server.stream;

import io.relay.core.dlq.DeadLetter;
import io.relay.core.engine.Engine;
import io.relay.core.engine.EngineListener;
import io.relay.core.util.Json;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Bridges engine callbacks onto Server-Sent Events: discrete transit/terminal/dlq
 * messages in real time plus a stats snapshot every second.
 */
@Component
public class SseHub implements EngineListener {

    private final Engine engine;
    private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseHub(Engine engine) {
        this.engine = engine;
        engine.addListener(this);
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        emitters.add(emitter);
        send(emitter, Map.of("type", "hello"));
        return emitter;
    }

    @Override
    public void onIngest(String pipelineId, String eventId, boolean duplicate) {
        broadcast(Map.of("type", "ingest", "pipeline", pipelineId, "eventId", eventId,
                "duplicate", duplicate));
    }

    @Override
    public void onTransit(String pipelineId, String fromNode, String toNode, String eventId) {
        broadcast(Map.of("type", "transit", "pipeline", pipelineId, "from", fromNode,
                "to", toNode, "eventId", eventId));
    }

    @Override
    public void onTerminal(String pipelineId, String eventId, String status) {
        broadcast(Map.of("type", "terminal", "pipeline", pipelineId, "eventId", eventId,
                "status", status));
    }

    @Override
    public void onDeadLetter(DeadLetter dl) {
        broadcast(Map.of("type", "dlq", "id", dl.id, "pipeline", dl.event.pipelineId(),
                "node", dl.nodeId, "error", dl.error));
    }

    @Scheduled(fixedRate = 1000)
    public void pushStats() {
        if (emitters.isEmpty()) {
            return;
        }
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("type", "stats");
        msg.put("queue", Map.of("backend", engine.queue().backend(), "size", engine.queue().size()));
        msg.put("dlqCount", engine.dlq().pendingCount());
        msg.put("pipelines", engine.stats().snapshot());
        broadcast(msg);
    }

    private void broadcast(Map<String, Object> msg) {
        for (SseEmitter emitter : emitters) {
            send(emitter, msg);
        }
    }

    private void send(SseEmitter emitter, Map<String, Object> msg) {
        try {
            emitter.send(SseEmitter.event().data(Json.write(msg)));
        } catch (Exception e) {
            emitters.remove(emitter);
        }
    }
}
