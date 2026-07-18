package io.relay.core.step;

/** Successful step outcome: continue (optionally with a branch route) or filter the event out. */
public record StepOut(boolean filtered, String detail, String route) {

    public static StepOut ok(String detail) {
        return new StepOut(false, detail, null);
    }

    public static StepOut ok(String detail, String route) {
        return new StepOut(false, detail, route);
    }

    public static StepOut filter(String detail) {
        return new StepOut(true, detail, null);
    }
}
