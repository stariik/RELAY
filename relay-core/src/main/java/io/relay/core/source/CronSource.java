package io.relay.core.source;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineValidationException;
import io.relay.core.step.Cfg;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Fires on a schedule: either {@code cron: "*&#47;5 * * * *"} or {@code every: 30s}.
 * Idempotency key is the scheduled fire time, so a fire is naturally unique.
 */
public class CronSource implements Source {

    private final CronExpr cron;
    private final long everyMs;
    private volatile boolean running;
    private Thread thread;

    public CronSource(NodeDef def) {
        String cronExpr = Cfg.str(def, "cron", null);
        String every = Cfg.str(def, "every", null);
        if (cronExpr == null && every == null) {
            throw new PipelineValidationException("cron source needs 'cron' or 'every'");
        }
        this.cron = cronExpr != null ? new CronExpr(cronExpr) : null;
        this.everyMs = every != null ? Cfg.duration(every, 60_000) : 0;
    }

    @Override
    public void start(SourceListener listener) {
        running = true;
        thread = Thread.ofVirtual().name("relay-src-cron").start(() -> loop(listener));
    }

    private void loop(SourceListener listener) {
        try {
            while (running) {
                long fireAt = cron != null
                        ? cron.next(ZonedDateTime.now()).toInstant().toEpochMilli()
                        : System.currentTimeMillis() + everyMs;
                long wait = fireAt - System.currentTimeMillis();
                if (wait > 0) {
                    Thread.sleep(wait);
                }
                if (!running) {
                    return;
                }
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("firedAt", fireAt);
                payload.put("firedAtIso", Instant.ofEpochMilli(fireAt).toString());
                listener.emit(payload, "cron:" + fireAt);
            }
        } catch (InterruptedException e) {
            // shutting down
        }
    }

    @Override
    public void close() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }
}
