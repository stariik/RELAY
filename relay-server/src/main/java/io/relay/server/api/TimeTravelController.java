package io.relay.server.api;

import io.relay.core.timetravel.TimeTravelService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TimeTravelController {

    public record Request(String eventId, String yaml) {}

    private final TimeTravelService timeTravel;

    public TimeTravelController(TimeTravelService timeTravel) {
        this.timeTravel = timeTravel;
    }

    /**
     * The signature move: replay a historical event through an edited pipeline
     * definition in dry-run mode and return original + modified executions for diffing.
     */
    @PostMapping("/api/timetravel/replay")
    public TimeTravelService.Result replay(@RequestBody Request request) {
        if (request.eventId() == null || request.yaml() == null) {
            throw new IllegalArgumentException("both 'eventId' and 'yaml' are required");
        }
        return timeTravel.dryRun(request.eventId(), request.yaml());
    }
}
