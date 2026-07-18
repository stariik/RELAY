package io.relay.core.pipeline;

import java.util.concurrent.ThreadLocalRandom;

/** Per-node retry configuration: exponential backoff with a small jitter. */
public class RetryPolicy {

    public static final RetryPolicy DEFAULT = new RetryPolicy();

    public int maxAttempts = 3;
    public long backoffMs = 250;
    public double multiplier = 2.0;
    public long maxBackoffMs = 15_000;

    /** Delay before attempt {@code failedAttempt + 1}, given that attempt {@code failedAttempt} just failed. */
    public long delayFor(int failedAttempt) {
        double raw = backoffMs * Math.pow(multiplier, Math.max(0, failedAttempt - 1));
        long base = (long) Math.min(raw, maxBackoffMs);
        long jitter = base <= 0 ? 0 : ThreadLocalRandom.current().nextLong(Math.max(1, base / 10));
        return base + jitter;
    }
}
