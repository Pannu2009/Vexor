/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. */
package com.arzh.vexor.feature.batching;

import java.util.List;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Dormant adapter for swarm section 22 (render batching planner,
 * provenance eligible declared). The planner and state tracker are
 * integrated with lifecycle cleanup (tracker invalidated on level
 * unload, so no stale render state survives a world/dimension change),
 * but there is NO draw-collection hook in the renderer yet and NO user
 * toggle: VEXOR has no renderer replacement to collect draws from, and
 * a switch that changed nothing would be a disconnected control.
 * {@link #plan} is the seam a future renderer pass calls; today nothing
 * calls it during rendering and no batching claim is made.
 */
public final class BatchingAdapter {
    private static final BatchPlanner PLANNER = new BatchPlanner();
    private static final StateTracker TRACKER = new StateTracker();
    private static boolean registered;

    private BatchingAdapter() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> TRACKER.invalidate());
    }

    /** Future renderer-pass seam. Not called by any render path yet. */
    public static BatchPlanner.Plan plan(List<DrawItem> items) {
        return PLANNER.plan(items);
    }

    public static StateTracker tracker() {
        return TRACKER;
    }

    public static void invalidate() {
        TRACKER.invalidate();
    }
}
