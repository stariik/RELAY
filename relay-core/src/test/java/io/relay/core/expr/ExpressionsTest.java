package io.relay.core.expr;

import io.relay.core.model.Event;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpressionsTest {

    private Map<String, Object> root() {
        Event event = new Event("e1", "p1", "http", "k1", 1721300000000L, false, Map.of());
        Map<String, Object> payload = new LinkedHashMap<>(Map.of(
                "title", "Java 21 Released",
                "count", 41
        ));
        return Expressions.rootFor(event, payload, new LinkedHashMap<>());
    }

    @Test
    void evaluatesBooleansStringsAndArithmetic() {
        Map<String, Object> root = root();
        assertTrue(Expressions.evalBool("payload.title.toLowerCase().contains('java')", root));
        assertEquals(42, Expressions.eval("payload.count + 1", root));
        assertEquals("http", Expressions.eval("event.source", root));
        assertNull(Expressions.eval("payload.missing", root), "missing keys read as null");
        assertEquals("fallback", Expressions.eval("payload.missing ?: 'fallback'", root));
    }

    @Test
    void interpolatesTemplates() {
        assertEquals("[Java 21 Released] n=41",
                Expressions.interpolate("[${payload.title}] n=${payload.count}", root()));
        assertEquals("no placeholders", Expressions.interpolate("no placeholders", root()));
        assertThrows(IllegalArgumentException.class,
                () -> Expressions.interpolate("${payload.title", root()));
    }

    @Test
    void setPathCreatesIntermediateMapsAndDefaultsToPayload() {
        Map<String, Object> root = root();
        Expressions.setPath(root, "payload.image.size.width", 640);
        Expressions.setPath(root, "meta.route", "large");
        Expressions.setPath(root, "bare", true);
        assertEquals(640, Expressions.getPath(root, "payload.image.size.width"));
        assertEquals("large", Expressions.getPath(root, "meta.route"));
        assertEquals(true, Expressions.getPath(root, "payload.bare"), "bare paths default into payload");
    }

    @Test
    void sandboxBlocksTypeReferences() {
        assertThrows(Exception.class,
                () -> Expressions.eval("T(java.lang.Runtime).getRuntime()", root()),
                "type references must be rejected by the sandboxed context");
    }

    @Test
    void timeVariablesExist() {
        String date = String.valueOf(Expressions.eval("#date", root()));
        assertTrue(date.matches("\\d{4}-\\d{2}-\\d{2}"), "got: " + date);
        assertTrue(((Number) Expressions.eval("#now", root())).longValue() > 0);
    }
}
