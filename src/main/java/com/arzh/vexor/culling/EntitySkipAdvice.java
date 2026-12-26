package com.arzh.vexor.culling;

/**
 * Advice contract consumed from the entity tick/render skipping part
 * (Part 3). Render and tick advice are separate domains: render advice
 * never skips a tick and tick advice never skips a render.
 */
public record EntitySkipAdvice(Advice render, Advice tick) {

    public enum Advice {
        DO_WORK,
        SKIP,
        UNKNOWN
    }

    public static final EntitySkipAdvice UNKNOWN =
            new EntitySkipAdvice(Advice.UNKNOWN, Advice.UNKNOWN);
    public static final EntitySkipAdvice DO_ALL =
            new EntitySkipAdvice(Advice.DO_WORK, Advice.DO_WORK);
}
