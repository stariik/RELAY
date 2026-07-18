package io.relay.server.queue;

import io.relay.core.queue.EventQueue;
import io.relay.core.queue.WorkItem;
import io.relay.core.util.Json;
import redis.clients.jedis.JedisPool;

import java.util.List;

/**
 * Redis-backed queue (RPUSH/BLPOP on a single list). Selected automatically when a
 * local Redis answers PING; the engine works identically on the in-memory queue,
 * this one just survives restarts and can be shared by multiple workers.
 */
public class RedisEventQueue implements EventQueue {

    private static final String KEY = "relay:queue";

    private final JedisPool pool;

    public RedisEventQueue(String host, int port) {
        this.pool = new JedisPool(host, port);
        try (var jedis = pool.getResource()) {
            jedis.ping();
        }
    }

    @Override
    public void push(WorkItem item) {
        try (var jedis = pool.getResource()) {
            jedis.rpush(KEY, Json.write(item));
        }
    }

    @Override
    public WorkItem poll(long timeoutMs) {
        try (var jedis = pool.getResource()) {
            // BLPOP granularity is seconds; round sub-second polls up to 1s
            List<String> r = jedis.blpop((int) Math.max(1, timeoutMs / 1000), KEY);
            return r == null ? null : Json.read(r.get(1), WorkItem.class);
        }
    }

    @Override
    public int size() {
        try (var jedis = pool.getResource()) {
            return (int) jedis.llen(KEY);
        }
    }

    @Override
    public String backend() {
        return "redis";
    }

    @Override
    public void close() {
        pool.close();
    }
}
