package io.relay.core.sink.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.sink.Sink;
import io.relay.core.step.Cfg;
import io.relay.core.util.Http;
import io.relay.core.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** POSTs the payload (or a rendered body) to a local webhook. Loopback-only by default. */
public class WebhookSink implements Sink {

    private final String urlTemplate;
    private final String method;
    private final String bodyTemplate;
    private final long timeoutMs;
    private final Map<String, String> headers = new LinkedHashMap<>();

    public WebhookSink(NodeDef def) {
        this.urlTemplate = Cfg.req(def, "url");
        this.method = Cfg.str(def, "method", "POST").toUpperCase();
        this.bodyTemplate = Cfg.str(def, "body", null);
        this.timeoutMs = Cfg.lng(def, "timeoutMs", 5000);
        Cfg.map(def, "headers").forEach((k, v) -> headers.put(k, String.valueOf(v)));
    }

    @Override
    public String apply(ExecContext ctx) throws Exception {
        String target = ctx.interpolate(urlTemplate);
        String body = bodyTemplate != null ? ctx.interpolate(bodyTemplate) : Json.write(ctx.payload);
        if (ctx.dryRun) {
            return "would " + method + " " + target + " (" + body.length() + " chars)";
        }
        URI uri = URI.create(target);
        Http.guardLocal(uri);
        HttpRequest.Builder rb = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeoutMs))
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (!headers.containsKey("Content-Type")) {
            rb.header("Content-Type", "application/json");
        }
        headers.forEach((k, v) -> rb.header(k, ctx.interpolate(v)));
        HttpResponse<Void> resp = Http.CLIENT.send(rb.build(), HttpResponse.BodyHandlers.discarding());
        if (resp.statusCode() >= 400) {
            throw new IOException("webhook " + method + " " + target + " returned HTTP " + resp.statusCode());
        }
        return method + " " + target + " -> " + resp.statusCode();
    }
}
