package com.arzh.vexor.tick;

/** What the adapter should do with one entity this tick. */
public enum SkipDecision {
    RUN_BOTH(true, true),
    SKIP_TICK(false, true),
    SKIP_RENDER(true, false),
    SKIP_BOTH(false, false);

    private final boolean tick;
    private final boolean render;

    SkipDecision(boolean tick, boolean render) {
        this.tick = tick;
        this.render = render;
    }

    public boolean shouldTick() {
        return tick;
    }

    public boolean shouldRender() {
        return render;
    }

    static SkipDecision of(boolean tick, boolean render) {
        if (tick && render) {
            return RUN_BOTH;
        }
        if (tick) {
            return SKIP_RENDER;
        }
        return render ? SKIP_TICK : SKIP_BOTH;
    }
}
