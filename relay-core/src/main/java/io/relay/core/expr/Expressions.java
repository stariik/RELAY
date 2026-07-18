package io.relay.core.expr;

import io.relay.core.model.Event;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RELAY's expression language is SpEL evaluated in a sandboxed context:
 * data binding over the event maps plus instance method calls (String::contains etc.),
 * no type references, no constructors, no reflection escape hatches.
 *
 * Expressions see three roots: {@code event} (metadata), {@code payload}, {@code meta},
 * and the variables {@code #now}, {@code #nowIso}, {@code #date}.
 */
public final class Expressions {

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();
    private static final Map<String, Expression> CACHE = new ConcurrentHashMap<>();
    private static final DateTimeFormatter ISO =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private Expressions() {}

    public static Object eval(String expr, Map<String, Object> root) {
        Expression parsed = CACHE.computeIfAbsent(expr, PARSER::parseExpression);
        SimpleEvaluationContext ctx = SimpleEvaluationContext
                .forPropertyAccessors(new MapPropertyAccessor())
                .withInstanceMethods()
                .build();
        long now = System.currentTimeMillis();
        ctx.setVariable("now", now);
        ctx.setVariable("nowIso", ISO.format(Instant.ofEpochMilli(now)));
        ctx.setVariable("date", DATE.format(Instant.ofEpochMilli(now)));
        return parsed.getValue(ctx, root);
    }

    public static boolean evalBool(String expr, Map<String, Object> root) {
        Object v = eval(expr, root);
        if (v instanceof Boolean b) {
            return b;
        }
        return Boolean.parseBoolean(String.valueOf(v));
    }

    /** Replaces every {@code ${expr}} in the template with its evaluated value. */
    public static String interpolate(String template, Map<String, Object> root) {
        if (template == null || !template.contains("${")) {
            return template;
        }
        StringBuilder out = new StringBuilder(template.length() + 16);
        int i = 0;
        while (i < template.length()) {
            int start = template.indexOf("${", i);
            if (start < 0) {
                out.append(template, i, template.length());
                break;
            }
            out.append(template, i, start);
            int depth = 1;
            int j = start + 2;
            while (j < template.length() && depth > 0) {
                char c = template.charAt(j);
                if (c == '{') depth++;
                else if (c == '}') depth--;
                j++;
            }
            if (depth != 0) {
                throw new IllegalArgumentException("unbalanced ${ in template: " + template);
            }
            Object v = eval(template.substring(start + 2, j - 1), root);
            out.append(v == null ? "" : String.valueOf(v));
            i = j;
        }
        return out.toString();
    }

    /**
     * Writes a value at a dot path like {@code payload.image.width}, creating
     * intermediate maps. A path with no prefix defaults into {@code payload}.
     */
    @SuppressWarnings("unchecked")
    public static void setPath(Map<String, Object> root, String path, Object value) {
        String effective = path.contains(".") ? path : "payload." + path;
        String[] parts = effective.split("\\.");
        Map<String, Object> cur = root;
        for (int i = 0; i < parts.length - 1; i++) {
            Object next = cur.get(parts[i]);
            if (!(next instanceof Map)) {
                next = new LinkedHashMap<String, Object>();
                cur.put(parts[i], next);
            }
            cur = (Map<String, Object>) next;
        }
        cur.put(parts[parts.length - 1], value);
    }

    /** Reads a value at a dot path from a map, or null if any segment is missing. */
    public static Object getPath(Map<String, Object> root, String path) {
        Object cur = root;
        for (String part : path.split("\\.")) {
            if (!(cur instanceof Map<?, ?> m)) {
                return null;
            }
            cur = m.get(part);
        }
        return cur;
    }

    /** Builds the expression root for one event: {event, payload, meta}. */
    public static Map<String, Object> rootFor(Event event, Map<String, Object> payload, Map<String, Object> meta) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("id", event.id());
        ev.put("ts", event.ts());
        ev.put("source", event.sourceType());
        ev.put("pipeline", event.pipelineId());
        ev.put("key", event.idempotencyKey());
        ev.put("replay", event.replay());
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("event", ev);
        root.put("payload", payload);
        root.put("meta", meta);
        return root;
    }
}
