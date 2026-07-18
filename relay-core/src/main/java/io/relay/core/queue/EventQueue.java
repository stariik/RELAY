package io.relay.core.queue;

/**
 * The queue between sources and workers. Implementations: in-memory (default)
 * and Redis (picked automatically when a local Redis responds to PING).
 */
public interface EventQueue extends AutoCloseable {

    /** Enqueue; may block when the queue is at capacity (that blocking IS the backpressure). */
    void push(WorkItem item);

    /** Blocking poll; returns null on timeout. */
    WorkItem poll(long timeoutMs) throws InterruptedException;

    int size();

    String backend();

    @Override
    default void close() {
    }
}
