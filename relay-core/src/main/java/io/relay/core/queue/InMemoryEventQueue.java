package io.relay.core.queue;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Bounded in-memory queue. {@code put} blocks producers when full, which
 * propagates backpressure all the way to the sources.
 */
public class InMemoryEventQueue implements EventQueue {

    private final LinkedBlockingQueue<WorkItem> queue;

    public InMemoryEventQueue(int capacity) {
        this.queue = new LinkedBlockingQueue<>(capacity);
    }

    @Override
    public void push(WorkItem item) {
        try {
            queue.put(item);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while enqueueing", e);
        }
    }

    @Override
    public WorkItem poll(long timeoutMs) throws InterruptedException {
        return queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public int size() {
        return queue.size();
    }

    @Override
    public String backend() {
        return "memory";
    }
}
