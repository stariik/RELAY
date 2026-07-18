package io.relay.server.api;

import io.relay.core.dlq.DeadLetter;
import io.relay.core.engine.Engine;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dlq")
public class DlqController {

    private final Engine engine;

    public DlqController(Engine engine) {
        this.engine = engine;
    }

    @GetMapping
    public List<DeadLetter> list() {
        return engine.dlq().list();
    }

    /** One-click replay: the event resumes at the node it died on, with its dying payload. */
    @PostMapping("/{id}/replay")
    public Map<String, String> replay(@PathVariable String id) {
        return Map.of("eventId", engine.replayDeadLetter(id));
    }
}
