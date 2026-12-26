package com.arzh.vexor.feature.visual;

/**
 * Pure visible-only animation tick decision. No Minecraft classes: the
 * client adapter tracks which animated textures (sprites) were actually
 * drawn recently and asks here whether this tick's frame advance may be
 * skipped for one of them.
 *
 * <p>Fail-open by construction, like the other VEXOR logic classes:
 * skipping happens only on positive knowledge that the animation is not
 * visible and has not been visible for longer than the grace period.
 * Visible, unknown visibility, exempt, disabled feature, a null config,
 * and any degenerate tick input all mean "tick exactly like vanilla".
 * In particular an adapter that cannot prove a texture was off-screen
 * must pass {@link Visibility#UNKNOWN}, never
 * {@link Visibility#NOT_VISIBLE}.
 *
 * <p>The grace period keeps a texture ticking for a short while after it
 * leaves the screen, so brief occlusions (turning away and back, a chunk
 * briefly culled) do not freeze it mid-cycle and pop on return. The cost
 * of a long absence is only phase: a texture skipped while unseen resumes
 * from the frame it froze on instead of the frame wall-clock time would
 * have reached. Nothing here touches gameplay state; animation phase is
 * client-visual only.
 *
 * <p>This class only decides. The adapter owns all game contact (which
 * sprites were drawn, GUI/HUD/held-item exemptions, applying the skip)
 * and must re-check the decision every tick rather than caching a skip,
 * so a texture ticks again on the very tick it becomes visible.
 */
public final class AnimationLogic {
    /** Client-visual only and fail-open, so it may default on. */
    public static final boolean DEFAULT_ENABLED = true;
    /** Keep ticking this long after last visibility (20 ticks = 1 second). */
    public static final int DEFAULT_GRACE_TICKS = 20;
    /**
     * Hard cap on the grace period (10 seconds): a typo in config must not
     * be able to keep every unseen texture ticking indefinitely.
     */
    public static final int MAX_GRACE_TICKS = 200;
    /**
     * Sentinel {@code lastVisibleTick} for "never drawn since tracking
     * started". Distinct from unknown: never-visible plus positively
     * not-visible now is exactly the case worth skipping.
     */
    public static final long NEVER_VISIBLE = Long.MIN_VALUE;

    /** What the adapter positively knows about a texture this tick. */
    public enum Visibility {
        /** Drawn (or about to be drawn) on screen. Always ticks. */
        VISIBLE,
        /** Positively known not to be drawn. The only skippable state. */
        NOT_VISIBLE,
        /** Adapter cannot prove either way. Always ticks. */
        UNKNOWN
    }

    private AnimationLogic() {}

    /**
     * Immutable settings snapshot. Values are normalised on construction
     * so a bad config can only ever shrink the saving, never widen it:
     * the grace period is clamped to {@code [0, MAX_GRACE_TICKS]}, where
     * 0 means "skip as soon as positively unseen".
     */
    public record Config(boolean enabled, int graceTicks) {
        public Config {
            graceTicks = Math.max(0, Math.min(MAX_GRACE_TICKS, graceTicks));
        }

        /** The shipped defaults: enabled, {@link #DEFAULT_GRACE_TICKS} grace. */
        public static Config defaults() {
            return new Config(DEFAULT_ENABLED, DEFAULT_GRACE_TICKS);
        }

        /** True when this config can never skip anything. */
        public boolean isDisabled() {
            return !enabled;
        }
    }

    /**
     * @param config           settings snapshot; {@code null} ticks
     * @param visibility       what is positively known this tick;
     *                         {@code null} counts as {@link Visibility#UNKNOWN}
     *                         and ticks
     * @param ticksSinceVisible ticks since the texture was last drawn;
     *                         {@code 0} = drawn this tick, a negative value
     *                         means "unknown" and ticks,
     *                         {@link Long#MAX_VALUE} means never drawn
     * @param exempt           caller-marked never-skip (GUI/HUD texture,
     *                         held or first-person item, whitelisted id,
     *                         first tick after a resource reload, ...);
     *                         always ticks
     * @return true only when this tick's frame advance may be skipped
     */
    public static boolean shouldSkip(Config config, Visibility visibility,
                                     long ticksSinceVisible, boolean exempt) {
        if (config == null || config.isDisabled() || exempt) return false;
        if (visibility != Visibility.NOT_VISIBLE) return false;
        if (ticksSinceVisible < 0) return false; // unknown age: tick
        return ticksSinceVisible > config.graceTicks();
    }

    /** Inverse of {@link #shouldSkip}, for adapters that read better this way. */
    public static boolean shouldTick(Config config, Visibility visibility,
                                     long ticksSinceVisible, boolean exempt) {
        return !shouldSkip(config, visibility, ticksSinceVisible, exempt);
    }

    /**
     * Boolean-visibility form for adapters that track drawn/not-drawn
     * exactly. {@code visible == false} must mean positively not drawn;
     * adapters that cannot prove that must use
     * {@link Visibility#UNKNOWN} with the enum form instead.
     */
    public static boolean shouldSkip(Config config, boolean visible,
                                     long ticksSinceVisible, boolean exempt) {
        return shouldSkip(config,
                visible ? Visibility.VISIBLE : Visibility.NOT_VISIBLE,
                ticksSinceVisible, exempt);
    }

    /** Inverse of the boolean-visibility {@link #shouldSkip}. */
    public static boolean shouldTick(Config config, boolean visible,
                                     long ticksSinceVisible, boolean exempt) {
        return !shouldSkip(config, visible, ticksSinceVisible, exempt);
    }

    /**
     * Tick-stamp form: the adapter stores the tick each texture was last
     * drawn (or {@link #NEVER_VISIBLE}) and passes the current tick.
     * Degenerate stamps (negative ticks, last-visible in the future after
     * a world change or clock reset) fail open to ticking.
     */
    public static boolean shouldSkip(Config config, Visibility visibility,
                                     long currentTick, long lastVisibleTick,
                                     boolean exempt) {
        return shouldSkip(config, visibility,
                ticksSinceVisible(currentTick, lastVisibleTick), exempt);
    }

    /** Inverse of the tick-stamp {@link #shouldSkip}. */
    public static boolean shouldTick(Config config, Visibility visibility,
                                     long currentTick, long lastVisibleTick,
                                     boolean exempt) {
        return !shouldSkip(config, visibility, currentTick, lastVisibleTick, exempt);
    }

    /**
     * Age of the last visibility, in ticks: {@code 0} when drawn this
     * tick, {@link Long#MAX_VALUE} when {@code lastVisibleTick} is
     * {@link #NEVER_VISIBLE}, and {@code -1} (unknown, which always
     * ticks) for any degenerate stamp pair.
     */
    public static long ticksSinceVisible(long currentTick, long lastVisibleTick) {
        if (lastVisibleTick == NEVER_VISIBLE) return Long.MAX_VALUE;
        if (currentTick < 0 || lastVisibleTick < 0 || lastVisibleTick > currentTick) {
            return -1;
        }
        return currentTick - lastVisibleTick;
    }

    /**
     * True while a positively-unseen texture is still inside its grace
     * period and must keep ticking. Unknown age counts as inside grace.
     */
    public static boolean withinGrace(Config config, long ticksSinceVisible) {
        if (config == null || config.isDisabled()) return true;
        return ticksSinceVisible < 0 || ticksSinceVisible <= config.graceTicks();
    }
}
