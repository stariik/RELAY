package io.relay.server.api;

import io.relay.core.engine.Engine;
import io.relay.core.engine.Pipeline;
import io.relay.core.util.Json;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * The HTTP event source. Idempotency: callers may pass X-Idempotency-Key;
 * otherwise the key is a SHA-256 of the body, so re-POSTing the same JSON is a duplicate.
 */
@RestController
public class IngestController {

    private final Engine engine;

    public IngestController(Engine engine) {
        this.engine = engine;
    }

    @PostMapping("/api/ingest/{pipelineId}")
    public ResponseEntity<Map<String, String>> ingest(
            @PathVariable String pipelineId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) Map<String, Object> body) {

        Pipeline pipeline = engine.pipelines().get(pipelineId);
        if (pipeline == null) {
            throw new NoSuchElementException("unknown pipeline: " + pipelineId);
        }
        if (!"http".equals(pipeline.def.source.type)) {
            throw new IllegalArgumentException("pipeline '" + pipelineId + "' has source type '"
                    + pipeline.def.source.type + "', not 'http'");
        }
        Map<String, Object> payload = body == null ? new LinkedHashMap<>() : body;
        String key = idempotencyKey != null ? idempotencyKey : "http:" + sha256(Json.write(payload));
        String eventId = engine.ingest(pipelineId, payload, key, false);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("eventId", eventId));
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
