package com.arzh.vexor.client.render.blend;

import java.util.Objects;

/**
 * Decides when a previous far-to-near sort has gone stale enough to redo.
 * Pose-based only: if the quad geometry itself changes, the caller must
 * {@link #reset()} (or sort unconditionally) — this class cannot see that.
 *
 * <p>Thresholds are derived, not tuned by feel; see docs/design/blend.md.
 * Summary: we tolerate depth-key error up to half a block at one section's
 * distance. Turning by θ moves a key at distance d by at most d·sinθ, which
 * gives the angle bound. Drift is bounded at a quarter section so small
 * movements inside a section do not force constant re-sorts, while crossing
 * into another section always does.
 *
 * <p>Not thread-safe; confine to the render thread.
 */
public final class ResortPolicy {

    /** Tolerated depth-key error, blocks: half a block, less than the
     *  spacing between distinct block faces. */
    static final double ERROR_BUDGET_BLOCKS = 0.5;

    /** Distance at which the error budget is enforced: one section. */
    static final double REFERENCE_DISTANCE_BLOCKS = CameraPose.SECTION_BLOCKS;

    /** Turn bound from the error budget: asin(0.5 / 16) ≈ 1.79 degrees. */
    static final double TURN_THRESHOLD_RADIANS =
            Math.asin(ERROR_BUDGET_BLOCKS / REFERENCE_DISTANCE_BLOCKS);

    /** Drift bound: a quarter section (4 blocks) from the last sort pose. */
    static final double DRIFT_THRESHOLD_BLOCKS = CameraPose.SECTION_BLOCKS / 4.0;

    private CameraPose lastSortPose;

    /**
     * Returns true if a sort done at the remembered pose is stale for
     * {@code pose}: different camera section, turned past the derived angle
     * bound, or drifted past the derived distance bound. Also true when no
     * sort has been recorded yet. Does not update the remembered pose;
     * call {@link #recordSort(CameraPose)} after actually sorting.
     */
    public boolean resortDue(CameraPose pose) {
        Objects.requireNonNull(pose, "pose");
        if (lastSortPose == null) {
            return true;
        }
        if (pose.sectionX() != lastSortPose.sectionX()
                || pose.sectionY() != lastSortPose.sectionY()
                || pose.sectionZ() != lastSortPose.sectionZ()) {
            return true;
        }
        double dx = pose.x() - lastSortPose.x();
        double dy = pose.y() - lastSortPose.y();
        double dz = pose.z() - lastSortPose.z();
        if (dx * dx + dy * dy + dz * dz
                > DRIFT_THRESHOLD_BLOCKS * DRIFT_THRESHOLD_BLOCKS) {
            return true;
        }
        return angleBetween(pose, lastSortPose) > TURN_THRESHOLD_RADIANS;
    }

    /** Remembers {@code pose} as the pose of the most recent sort. */
    public void recordSort(CameraPose pose) {
        lastSortPose = Objects.requireNonNull(pose, "pose").normalised();
    }

    /** Forgets the last sort; the next {@link #resortDue} returns true. */
    public void reset() {
        lastSortPose = null;
    }

    private static double angleBetween(CameraPose a, CameraPose b) {
        CameraPose ua = a.normalised();
        // b is stored normalised by recordSort.
        double dot = ua.forwardX() * b.forwardX()
                + ua.forwardY() * b.forwardY()
                + ua.forwardZ() * b.forwardZ();
        // Clamp against rounding pushing the dot product outside [-1, 1].
        dot = Math.max(-1.0, Math.min(1.0, dot));
        return Math.acos(dot);
    }
}
