package io.relay.core.util;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

/** Shared HTTP client plus the localhost guard for outbound side effects. */
public final class Http {

    public static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private Http() {}

    /**
     * http-call steps and webhook sinks may only target loopback by default —
     * RELAY is a local tool and should not surprise anyone by calling the internet.
     * Override with {@code -Drelay.allow-external-http=true}.
     */
    public static void guardLocal(URI uri) {
        if (Boolean.getBoolean("relay.allow-external-http")) {
            return;
        }
        String host = uri.getHost();
        boolean local = host != null && (host.equalsIgnoreCase("localhost")
                || host.startsWith("127.")
                || host.equals("::1") || host.equals("[::1]"));
        if (!local) {
            throw new IllegalArgumentException("non-local HTTP target blocked: " + host
                    + " (run with -Drelay.allow-external-http=true to allow)");
        }
    }
}
