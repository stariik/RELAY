package io.relay.core.source;

/** An event source. Emits payload + idempotency key pairs until closed. */
public interface Source {

    void start(SourceListener listener);

    void close();
}
