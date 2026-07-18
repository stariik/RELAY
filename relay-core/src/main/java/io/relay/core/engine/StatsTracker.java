package io.relay.core.engine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Per-node counters plus a 60-second sliding window that drives the
 * green/amber/red health shown on the flow graph.
 */
public class StatsTracker {

    public static final String OK = "ok";
    public static final String ERROR = "error";
    public static final String RETRY = "retry";
    public static final String FILTERED = "filtered";

    private static final long WINDOW_MS = 60_000;

    private static final class NodeStats {
        final LongAdder ok = new LongAdder();
        final LongAdder error = new LongAdder();
        final LongAdder retry = new LongAdder();
        final LongAdder filtered = new LongAdder();
        final Deque<long[]> window = new ArrayDeque<>(); // [ts, kindOrdinal] 0=ok 1=error 2=retry
    }

    private final Map<String, NodeStats> nodes = new ConcurrentHashMap<>();

    public void hit(String pipelineId, String nodeId, String kind) {
        NodeStats s = nodes.computeIfAbsent(pipelineId + "/" + nodeId, k -> new NodeStats());
        long now = System.currentTimeMillis();
        int ord;
        switch (kind) {
            case ERROR -> { s.error.increment(); ord = 1; }
            case RETRY -> { s.retry.increment(); ord = 2; }
            case FILTERED -> { s.filtered.increment(); ord = 0; }
            default -> { s.ok.increment(); ord = 0; }
        }
        synchronized (s.window) {
            s.window.addLast(new long[]{now, ord});
            prune(s.window, now);
        }
    }

    private static void prune(Deque<long[]> window, long now) {
        while (!window.isEmpty() && window.peekFirst()[0] < now - WINDOW_MS) {
            window.removeFirst();
        }
    }

    /** pipelineId -> nodeId -> {ok, error, retry, filtered, ratePerMin, health}. */
    public Map<String, Map<String, Map<String, Object>>> snapshot() {
        Map<String, Map<String, Map<String, Object>>> out = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        nodes.forEach((key, s) -> {
            int slash = key.indexOf('/');
            String pipeline = key.substring(0, slash);
            String node = key.substring(slash + 1);
            int recentTotal;
            int recentErrors;
            int recentRetries;
            long lastKind = 0;
            synchronized (s.window) {
                prune(s.window, now);
                recentTotal = s.window.size();
                recentErrors = (int) s.window.stream().filter(w -> w[1] == 1).count();
                recentRetries = (int) s.window.stream().filter(w -> w[1] == 2).count();
                if (!s.window.isEmpty()) {
                    lastKind = s.window.peekLast()[1];
                }
            }
            String health;
            if (recentErrors > 0 && (lastKind == 1 || recentErrors * 2 >= recentTotal)) {
                health = "red";
            } else if (recentErrors > 0 || recentRetries > 0) {
                health = "amber";
            } else {
                health = "green";
            }
            Map<String, Object> stat = new LinkedHashMap<>();
            stat.put("ok", s.ok.sum());
            stat.put("error", s.error.sum());
            stat.put("retry", s.retry.sum());
            stat.put("filtered", s.filtered.sum());
            stat.put("ratePerMin", recentTotal);
            stat.put("health", health);
            out.computeIfAbsent(pipeline, k -> new LinkedHashMap<>()).put(node, stat);
        });
        return out;
    }
}
