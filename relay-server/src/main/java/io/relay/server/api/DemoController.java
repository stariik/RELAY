package io.relay.server.api;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Self-contained demo endpoints so the example pipelines run with zero internet:
 * a synthetic RSS feed for the rss-digest pipeline and a deliberately flaky
 * endpoint that makes retries, backoff and the DLQ visible in the UI.
 */
@RestController
@RequestMapping("/api/demo")
public class DemoController {

    /** A new item appears every BUCKET_MS; ~half match the digest's keyword filter. */
    private static final long BUCKET_MS = 45_000;
    private static final String[] TITLES = {
            "Java 21 virtual threads field notes",
            "Weekend photography walk",
            "RELAY 1.0 release notes",
            "Cooking with cast iron, part 3",
            "Why append-only logs win",
            "Java GC tuning for laptops",
            "A tour of unremarkable bridges",
            "Release engineering war stories",
    };

    @GetMapping(value = "/feed.xml", produces = "application/rss+xml")
    public String feed() {
        long bucket = System.currentTimeMillis() / BUCKET_MS;
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            long b = bucket - i;
            String title = TITLES[(int) Math.floorMod(b, TITLES.length)];
            String pubDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
                    ZonedDateTime.ofInstant(Instant.ofEpochMilli(b * BUCKET_MS), ZoneOffset.UTC));
            items.append("""
                        <item>
                          <title>%s</title>
                          <link>http://localhost:8080/api/demo/feed.xml#%d</link>
                          <guid>relay-demo-%d</guid>
                          <pubDate>%s</pubDate>
                          <description>Synthetic demo item %d</description>
                        </item>
                    """.formatted(title, b, b, pubDate, b));
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>RELAY demo feed</title>
                    <link>http://localhost:8080/api/demo/feed.xml</link>
                    <description>Synthetic items for the rss-digest example pipeline</description>
                %s  </channel>
                </rss>
                """.formatted(items);
    }

    @PostMapping("/flaky")
    public ResponseEntity<Map<String, Object>> flaky(@RequestParam(defaultValue = "0.35") double rate) {
        double roll = ThreadLocalRandom.current().nextDouble();
        if (roll < rate) {
            return ResponseEntity.internalServerError()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("status", "error", "roll", roll, "note", "flaky by design"));
        }
        return ResponseEntity.ok(Map.of("status", "ok", "roll", roll, "ts", System.currentTimeMillis()));
    }
}
