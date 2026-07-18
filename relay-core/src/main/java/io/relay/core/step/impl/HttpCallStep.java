package io.relay.core.step.impl;

import io.relay.core.engine.ExecContext;
import io.relay.core.expr.Expressions;
import io.relay.core.model.StepResult;
import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.step.Step;
import io.relay.core.step.StepOut;
import io.relay.core.util.Http;
import io.relay.core.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Calls an HTTP endpoint (loopback-only by default) and stores the response at
 * {@code assignTo}. In dry-run mode the network is never touched: the step reuses
 * the response captured in the original run's journal, or marks itself skipped.
 */
public class HttpCallStep implements Step {

    private final NodeDef def;
    private final String url;
    private final String method;
    private final String body;
    private final String assignTo;
    private final long timeoutMs;
    private final Map<String, String> headers = new LinkedHashMap<>();

    public HttpCallStep(NodeDef def) {
        this.def = def;
        this.url = Cfg.req(def, "url");
        this.body = Cfg.str(def, "body", null);
        this.method = Cfg.str(def, "method", body != null ? "POST" : "GET").toUpperCase();
        this.assignTo = Cfg.str(def, "assignTo", "payload.http");
        this.timeoutMs = Cfg.lng(def, "timeoutMs", 5000);
        Cfg.map(def, "headers").forEach((k, v) -> headers.put(k, String.valueOf(v)));
    }

    @Override
    public StepOut apply(ExecContext ctx) throws Exception {
        String target = ctx.interpolate(url);
        if (ctx.dryRun) {
            return dryRun(ctx, target);
        }
        URI uri = URI.create(target);
        Http.guardLocal(uri);

        HttpRequest.Builder rb = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(timeoutMs));
        headers.forEach((k, v) -> rb.header(k, ctx.interpolate(v)));
        if (body != null) {
            String rendered = ctx.interpolate(body);
            if (!headers.containsKey("Content-Type")) {
                rb.header("Content-Type", "application/json");
            }
            rb.method(method, HttpRequest.BodyPublishers.ofString(rendered));
        } else {
            rb.method(method, HttpRequest.BodyPublishers.noBody());
        }

        HttpResponse<String> resp = Http.CLIENT.send(rb.build(), HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 400) {
            throw new IOException("HTTP " + resp.statusCode() + " from " + method + " " + target
                    + trimmed(resp.body()));
        }
        Expressions.setPath(ctx.exprRoot(), assignTo, parseResponse(resp));
        return StepOut.ok("HTTP " + method + " " + target + " -> " + resp.statusCode());
    }

    private StepOut dryRun(ExecContext ctx, String target) {
        StepResult original = ctx.originalLookup == null ? null : ctx.originalLookup.apply(def.id);
        if (original != null && StepResult.OK.equals(original.status()) && original.payloadAfter() != null
                && assignTo.startsWith("payload.")) {
            Object recorded = Expressions.getPath(original.payloadAfter(),
                    assignTo.substring("payload.".length()));
            if (recorded != null) {
                Expressions.setPath(ctx.exprRoot(), assignTo, recorded);
                return StepOut.ok("dry-run: reused recorded response for " + method + " " + target);
            }
        }
        return StepOut.ok("dry-run: skipped " + method + " " + target + " (no recorded response)");
    }

    private Map<String, Object> parseResponse(HttpResponse<String> resp) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", resp.statusCode());
        String text = resp.body() == null ? "" : resp.body().trim();
        if (text.startsWith("{")) {
            try {
                out.put("body", Json.readMap(text));
                return out;
            } catch (RuntimeException ignored) {
                // fall through to raw text
            }
        }
        out.put("body", text.length() > 4000 ? text.substring(0, 4000) : text);
        return out;
    }

    private static String trimmed(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String t = body.strip();
        return ": " + (t.length() > 160 ? t.substring(0, 160) + "..." : t);
    }
}
