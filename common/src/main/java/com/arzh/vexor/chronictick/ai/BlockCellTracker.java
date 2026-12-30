package com.arzh.vexor.chronictick.ai;

/**
 * Tracks the block cell an entity occupies so fluid / inside-block checks
 * can be skipped while the entity has not crossed a block boundary and the
 * world has not changed (spec section 5.2).
 *
 * <p>Both conditions are required. Staying in the same cell is not enough on
 * its own, because the block in that cell can change under the entity; the
 * caller-supplied world version must therefore increase on any relevant
 * block change. Cell coordinates use exact floor semantics, including for
 * negative positions. One instance per entity; not thread-safe.
 */
public final class BlockCellTracker {

    public record Cell(int x, int y, int z) {
        public static Cell ofPosition(double x, double y, double z) {
            return new Cell(
                    SectionKey.floorToInt(x), SectionKey.floorToInt(y), SectionKey.floorToInt(z));
        }
    }

    private boolean valid;
    private Cell cell;
    private long worldVersion;

    /**
     * Returns {@code true} when the caller must run its inside-block/fluid
     * checks now, and records the current cell and world version as checked.
     * Returns {@code false} only when the previous check provably still
     * holds: same cell, same world version.
     *
     * <p>Call this only at the point where a {@code true} answer will be
     * acted on in the same tick.
     */
    public boolean needsInsideCheck(AiConfig config, double x, double y, double z, long currentWorldVersion) {
        Cell current = Cell.ofPosition(x, y, z);
        boolean mustCheck = !config.canSkipMovementChecks()
                || !valid
                || !current.equals(cell)
                || currentWorldVersion != worldVersion;
        cell = current;
        worldVersion = currentWorldVersion;
        valid = true;
        return mustCheck;
    }

    public void reset() {
        valid = false;
        cell = null;
    }

    public boolean isValid() {
        return valid;
    }

    /** Last recorded cell, or {@code null} before the first check / after reset. */
    public Cell cell() {
        return cell;
    }
}
