package io.relay.server;

import io.relay.core.model.EventStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * End-to-end over real HTTP: ingest -> engine -> sink file, then the same event
 * time-travelled through an edited pipeline, verified side-effect-free.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IngestFlowIntegrationTest {

    static Path workDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws IOException {
        workDir = Files.createTempDirectory("relay-it");
        Path pipelines = workDir.resolve("pipelines");
        Files.createDirectories(pipelines);
        Files.writeString(pipelines.resolve("it-pipe.yaml"), """
                id: it-pipe
                name: "Integration Test Pipe"
                source: { type: http }
                steps:
                  - id: shout
                    type: transform
                    set: { payload.loud: "payload.message.toUpperCase()" }
                sinks:
                  - id: log
                    type: append-log
                    path: "%s"
                    line: "${payload.loud}"
                """.formatted(workDir.resolve("out/it.log").toString().replace("\\", "/")));
        registry.add("relay.data-dir", () -> workDir.resolve("data").toString());
        registry.add("relay.pipelines-dir", pipelines::toString);
        registry.add("relay.queue", () -> "memory");
    }

    @Autowired
    TestRestTemplate rest;

    static String eventId;

    @BeforeAll
    static void quiet() {
        // nothing — placeholder to keep JUnit lifecycle explicit
    }

    @Test
    @Order(1)
    void ingestFlowsThroughPipelineIntoSink() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> resp = rest.postForEntity("/api/ingest/it-pipe",
                new HttpEntity<>(Map.of("message", "hello relay"), headers), Map.class);
        assertEquals(HttpStatus.ACCEPTED, resp.getStatusCode());
        eventId = (String) resp.getBody().get("eventId");
        assertNotNull(eventId);

        awaitStatus(eventId, EventStatus.COMPLETED.name());
        List<String> lines = Files.readAllLines(workDir.resolve("out/it.log"));
        assertEquals(List.of("HELLO RELAY"), lines);
    }

    @Test
    @Order(2)
    void duplicatePostIsDroppedByIdempotencyKey() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // identical body => identical SHA-256 idempotency key
        ResponseEntity<Map> resp = rest.postForEntity("/api/ingest/it-pipe",
                new HttpEntity<>(Map.of("message", "hello relay"), headers), Map.class);
        String dupId = (String) resp.getBody().get("eventId");
        awaitStatus(dupId, EventStatus.DUPLICATE.name());
    }

    @Test
    @Order(3)
    void timeTravelDryRunDiffsWithoutSideEffects() throws Exception {
        String editedYaml = """
                id: it-pipe
                source: { type: http }
                steps:
                  - id: shout
                    type: transform
                    set: { payload.loud: "'!! ' + payload.message.toUpperCase() + ' !!'" }
                sinks:
                  - id: log
                    type: append-log
                    path: "%s"
                    line: "${payload.loud}"
                """.formatted(workDir.resolve("out/it.log").toString().replace("\\", "/"));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> resp = rest.postForEntity("/api/timetravel/replay",
                new HttpEntity<>(Map.of("eventId", eventId, "yaml", editedYaml), headers), Map.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());

        Map<String, Object> modified = (Map<String, Object>) resp.getBody().get("modified");
        assertEquals("COMPLETED", modified.get("status"));
        assertEquals(Boolean.TRUE, modified.get("dryRun"));
        List<Map<String, Object>> steps = (List<Map<String, Object>>) modified.get("steps");
        Map<String, Object> shout = steps.stream()
                .filter(s -> s.get("nodeId").equals("shout")).findFirst().orElseThrow();
        assertEquals("!! HELLO RELAY !!", ((Map<String, Object>) shout.get("payloadAfter")).get("loud"));

        // dry-run left the real sink alone
        assertEquals(List.of("HELLO RELAY"), Files.readAllLines(workDir.resolve("out/it.log")));
        // and nothing landed in the DLQ along the way
        assertEquals(0, rest.getForObject("/api/dlq", List.class).size());
    }

    private void awaitStatus(String id, String expected) {
        long deadline = System.currentTimeMillis() + 5000;
        String last = "?";
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<Map> r = rest.getForEntity("/api/events/" + id, Map.class);
            if (r.getStatusCode().is2xxSuccessful() && r.getBody() != null) {
                last = String.valueOf(r.getBody().get("status"));
                if (expected.equals(last)) {
                    return;
                }
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        fail("event " + id + " never reached " + expected + " (last: " + last + ")");
    }
}
