package io.relay.core.source;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CronExprTest {

    private static final ZoneId Z = ZoneId.of("UTC");

    private static ZonedDateTime at(int y, int mo, int d, int h, int mi) {
        return ZonedDateTime.of(y, mo, d, h, mi, 0, 0, Z);
    }

    @Test
    void everyFiveMinutes() {
        assertEquals(at(2026, 7, 18, 10, 5), new CronExpr("*/5 * * * *").next(at(2026, 7, 18, 10, 3)));
        assertEquals(at(2026, 7, 18, 10, 5), new CronExpr("*/5 * * * *").next(at(2026, 7, 18, 10, 4)));
        assertEquals(at(2026, 7, 18, 10, 10), new CronExpr("*/5 * * * *").next(at(2026, 7, 18, 10, 5)));
    }

    @Test
    void mondayNoon() {
        // 2026-07-18 is a Saturday; next Monday is the 20th
        assertEquals(at(2026, 7, 20, 12, 0), new CronExpr("0 12 * * 1").next(at(2026, 7, 18, 9, 0)));
    }

    @Test
    void firstOfMonthAndSundayAsSeven() {
        assertEquals(at(2026, 8, 1, 9, 15), new CronExpr("15 9 1 * *").next(at(2026, 7, 18, 0, 0)));
        // 7 must normalize to Sunday (2026-07-19)
        assertEquals(at(2026, 7, 19, 8, 0), new CronExpr("0 8 * * 7").next(at(2026, 7, 18, 12, 0)));
    }

    @Test
    void listsRangesAndSteps() {
        CronExpr expr = new CronExpr("0,30 9-17 * * *");
        assertEquals(at(2026, 7, 18, 9, 0), expr.next(at(2026, 7, 18, 8, 45)));
        assertEquals(at(2026, 7, 18, 9, 30), expr.next(at(2026, 7, 18, 9, 0)));
        assertEquals(at(2026, 7, 19, 9, 0), expr.next(at(2026, 7, 18, 17, 30)));
    }

    @Test
    void rejectsGarbage() {
        assertThrows(IllegalArgumentException.class, () -> new CronExpr("* * *"));
        assertThrows(IllegalArgumentException.class, () -> new CronExpr("61 * * * *"));
    }
}
