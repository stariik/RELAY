package io.relay.core.step;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.pipeline.PipelineValidationException;

import java.util.List;
import java.util.Map;

/** Typed readers for the free-form {@link NodeDef#config} map. */
public final class Cfg {

    private Cfg() {}

    public static String str(NodeDef n, String key, String def) {
        Object v = n.config.get(key);
        return v == null ? def : String.valueOf(v);
    }

    public static String req(NodeDef n, String key) {
        Object v = n.config.get(key);
        if (v == null) {
            throw new PipelineValidationException("node '" + n.id + "' (" + n.type + ") requires '" + key + "'");
        }
        return String.valueOf(v);
    }

    public static long lng(NodeDef n, String key, long def) {
        Object v = n.config.get(key);
        if (v == null) return def;
        if (v instanceof Number num) return num.longValue();
        return Long.parseLong(String.valueOf(v));
    }

    public static int integer(NodeDef n, String key, int def) {
        return (int) lng(n, key, def);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(NodeDef n, String key) {
        Object v = n.config.get(key);
        return v instanceof Map ? (Map<String, Object>) v : Map.of();
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> listOfMaps(NodeDef n, String key) {
        Object v = n.config.get(key);
        if (!(v instanceof List<?> list)) {
            return List.of();
        }
        return (List<Map<String, Object>>) list;
    }

    /** Parses "500ms", "20s", "5m", "2h" (a bare number means milliseconds). */
    public static long duration(String s, long def) {
        if (s == null || s.isBlank()) return def;
        String t = s.trim().toLowerCase();
        try {
            if (t.endsWith("ms")) return Long.parseLong(t.substring(0, t.length() - 2).trim());
            if (t.endsWith("s")) return Long.parseLong(t.substring(0, t.length() - 1).trim()) * 1000;
            if (t.endsWith("m")) return Long.parseLong(t.substring(0, t.length() - 1).trim()) * 60_000;
            if (t.endsWith("h")) return Long.parseLong(t.substring(0, t.length() - 1).trim()) * 3_600_000;
            return Long.parseLong(t);
        } catch (NumberFormatException e) {
            throw new PipelineValidationException("bad duration: '" + s + "' (use 500ms, 20s, 5m, 2h)");
        }
    }
}
