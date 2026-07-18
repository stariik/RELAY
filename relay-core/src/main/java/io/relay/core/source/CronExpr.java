package io.relay.core.source;

import java.time.ZonedDateTime;

/**
 * Minimal five-field cron (minute hour day-of-month month day-of-week).
 * Supports {@code *}, values, ranges, lists and steps: {@code *&#47;5}, {@code 1-5},
 * {@code 0,30}, {@code 10-50/10}. Day-of-week is 0-6, Sunday = 0 (7 also accepted).
 * When both day fields are restricted this implementation requires BOTH to match
 * (classic cron ORs them) — simpler and predictable for a local tool.
 */
public final class CronExpr {

    private final String src;
    private final boolean[] minutes = new boolean[60];
    private final boolean[] hours = new boolean[24];
    private final boolean[] daysOfMonth = new boolean[32];
    private final boolean[] months = new boolean[13];
    private final boolean[] daysOfWeek = new boolean[7];

    public CronExpr(String expr) {
        this.src = expr;
        String[] fields = expr.trim().split("\\s+");
        if (fields.length != 5) {
            throw new IllegalArgumentException("cron needs 5 fields (min hour dom mon dow): '" + expr + "'");
        }
        fill(fields[0], minutes, 0, 59);
        fill(fields[1], hours, 0, 23);
        fill(fields[2], daysOfMonth, 1, 31);
        fill(fields[3], months, 1, 12);
        fill(fields[4], daysOfWeek, 0, 6);
    }

    private static void fill(String field, boolean[] out, int min, int max) {
        for (String token : field.split(",")) {
            int step = 1;
            String range = token;
            int slash = token.indexOf('/');
            if (slash >= 0) {
                step = Integer.parseInt(token.substring(slash + 1));
                range = token.substring(0, slash);
            }
            int lo;
            int hi;
            if (range.equals("*")) {
                lo = min;
                hi = max;
            } else if (range.contains("-")) {
                String[] parts = range.split("-");
                lo = normalize(Integer.parseInt(parts[0]), max);
                hi = normalize(Integer.parseInt(parts[1]), max);
            } else {
                lo = normalize(Integer.parseInt(range), max);
                hi = slash >= 0 ? max : lo;
            }
            if (lo < min || hi > max || lo > hi) {
                throw new IllegalArgumentException("cron field out of range: '" + token + "'");
            }
            for (int v = lo; v <= hi; v += step) {
                out[v] = true;
            }
        }
    }

    /** Maps day-of-week 7 back to Sunday=0. */
    private static int normalize(int v, int max) {
        return (max == 6 && v == 7) ? 0 : v;
    }

    public ZonedDateTime next(ZonedDateTime after) {
        ZonedDateTime t = after.plusMinutes(1).withSecond(0).withNano(0);
        for (int i = 0; i < 366 * 24 * 60; i++) {
            if (months[t.getMonthValue()]
                    && daysOfMonth[t.getDayOfMonth()]
                    && daysOfWeek[t.getDayOfWeek().getValue() % 7]
                    && hours[t.getHour()]
                    && minutes[t.getMinute()]) {
                return t;
            }
            t = t.plusMinutes(1);
        }
        throw new IllegalStateException("no fire time within a year for cron: " + src);
    }

    @Override
    public String toString() {
        return src;
    }
}
