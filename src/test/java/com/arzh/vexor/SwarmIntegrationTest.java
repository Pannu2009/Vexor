/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. */
package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;

import com.arzh.vexor.feature.adaptive.mods.ModCategory;
import com.arzh.vexor.feature.adaptive.mods.ModInfo;
import com.arzh.vexor.feature.adaptive.mods.ModRating;
import com.arzh.vexor.feature.adaptive.mods.ModpackScanner;
import com.arzh.vexor.feature.adaptive.mods.ScanReport;
import com.arzh.vexor.feature.batching.BatchPlanner;
import com.arzh.vexor.feature.batching.BlendMode;
import com.arzh.vexor.feature.batching.CullMode;
import com.arzh.vexor.feature.batching.DepthFunc;
import com.arzh.vexor.feature.batching.DrawItem;
import com.arzh.vexor.feature.batching.RenderState;
import com.arzh.vexor.feature.immersive.Decision;
import com.arzh.vexor.feature.immersive.ImmersiveConfig;
import com.arzh.vexor.feature.immersive.ImmersivePolicy;
import com.arzh.vexor.feature.immersive.RenderTier;
import com.arzh.vexor.feature.immersive.Subject;
import com.arzh.vexor.feature.immersive.SubjectKind;
import com.arzh.vexor.feature.ui.SettingsLogic;
import com.arzh.vexor.feature.worldgen.ChunkKey;
import com.arzh.vexor.feature.worldgen.TaskPriority;
import com.arzh.vexor.feature.worldgen.WorldgenTask;
import com.arzh.vexor.feature.worldgen.WorldgenTaskQueue;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Swarm integration wave 1: only provenance-eligible sections
 * 12/17/22/23. Runtime NOT_RUN; these are pure-logic checks.
 */
class SwarmIntegrationTest {

    // ---- 12 worldgen queue ----
    @Test void worldgenOfferDrainComplete() {
        WorldgenTaskQueue q = new WorldgenTaskQueue(16, 4, 64, 100, 16, 0);
        ChunkKey key = new ChunkKey("minecraft:overworld", 1, 2);
        assertEquals(WorldgenTaskQueue.OfferResult.ACCEPTED,
                q.offer(new WorldgenTask(key, TaskPriority.NORMAL, 1, 0), 0).result());
        List<WorldgenTask> drained = q.drainForTick(1);
        assertEquals(1, drained.size());
        assertTrue(q.complete(key));
    }

    @Test void worldgenCancelDimensionAndClear() {
        WorldgenTaskQueue q = new WorldgenTaskQueue(16, 4, 64, 100, 16, 0);
        q.offer(new WorldgenTask(new ChunkKey("minecraft:overworld", 0, 0),
                TaskPriority.LOW, 1, 0), 0);
        q.offer(new WorldgenTask(new ChunkKey("minecraft:the_nether", 0, 0),
                TaskPriority.LOW, 1, 0), 0);
        assertEquals(1, q.cancelDimension("minecraft:overworld"));
        assertEquals(1, q.clear());
    }

    // ---- 17 adaptive modpack scan ----
    @Test void scanRatesAndCapsAdviceByCategory() {
        ScanReport report = new ModpackScanner().scan(List.of(
                new ModInfo("bigworld", "Big World", "", "", 0,
                        ModCategory.WORLDGEN, Set.of(), Set.of(), null),
                new ModInfo("tinyui", "Tiny UI", "", "", 0,
                        ModCategory.UI, Set.of(), Set.of(), null)));
        assertEquals(2, report.totalMods());
        for (ModRating r : report.ratings()) {
            if (r.mod().category() == ModCategory.WORLDGEN) {
                assertNotEquals(ModRating.Advice.CONSIDER_DISABLING, r.advice());
            }
        }
    }

    @Test void scanEmptyIsSafe() {
        assertEquals(0, new ModpackScanner().scan(List.of()).totalMods());
        assertEquals(0, ScanReport.empty().totalMods());
    }

    // ---- 22 batching planner ----
    private RenderState opaqueState(int texture) {
        return new RenderState(1, texture, BlendMode.OFF, DepthFunc.LEQUAL,
                true, CullMode.BACK, true);
    }

    @Test void batchingGroupsOpaqueByState() {
        BatchPlanner.Plan plan = new BatchPlanner().plan(List.of(
                DrawItem.opaque(1, 0, 10f, opaqueState(7), 0, 4),
                DrawItem.opaque(2, 0, 20f, opaqueState(7), 0, 4),
                DrawItem.opaque(3, 0, 30f, opaqueState(9), 0, 4)));
        assertEquals(2, plan.batches().size());
    }

    @Test void batchingOrderedItemsKeepSubmissionOrder() {
        RenderState blend = new RenderState(1, 7, BlendMode.ALPHA,
                DepthFunc.LEQUAL, false, CullMode.BACK, true);
        RenderState other = new RenderState(1, 9, BlendMode.ALPHA,
                DepthFunc.LEQUAL, false, CullMode.BACK, true);
        BatchPlanner.Plan plan = new BatchPlanner().plan(List.of(
                DrawItem.opaque(1, 0, 10f, blend, 0, 4),
                DrawItem.opaque(2, 0, 20f, other, 0, 4),
                DrawItem.opaque(3, 0, 30f, blend, 0, 4)));
        List<Long> order = plan.batches().stream()
                .flatMap(b -> b.items().stream()).map(DrawItem::id).toList();
        assertEquals(List.of(1L, 2L, 3L), order);
    }

    // ---- 23 immersive policy ----
    @Test void immersiveDefaultsOffFullRate() {
        ImmersivePolicy policy = new ImmersivePolicy(ImmersiveConfig.defaults());
        Decision d = policy.evaluate(new Subject(42, SubjectKind.SCALABLE_ENTITY,
                200.0 * 200.0, false, false, false, true), 7);
        assertEquals(RenderTier.FULL, d.renderTier());
        assertTrue(d.tickThisTick());
    }

    @Test void immersiveExemptAndNaNFailOpen() {
        ImmersivePolicy policy = new ImmersivePolicy(
                ImmersiveConfig.defaults().withEnabled(true));
        Decision exempt = policy.evaluate(new Subject(1, SubjectKind.SCALABLE_ENTITY,
                500.0 * 500.0, true, false, false, true), 3);
        assertEquals(RenderTier.FULL, exempt.renderTier());
        Decision nan = policy.evaluate(new Subject(2, SubjectKind.SCALABLE_ENTITY,
                Double.NaN, false, false, false, true), 3);
        assertEquals(RenderTier.FULL, nan.renderTier());
        assertTrue(nan.tickThisTick());
    }

    @Test void immersiveFarAnimalReducedTierNeverSkip() {
        ImmersivePolicy policy = new ImmersivePolicy(
                ImmersiveConfig.defaults().withEnabled(true));
        Decision d = policy.evaluate(new Subject(9, SubjectKind.SCALABLE_ENTITY,
                100.0 * 100.0, false, false, false, true), 0);
        assertNotEquals(RenderTier.SKIP, d.renderTier());
        assertNotEquals(RenderTier.FULL, d.renderTier());
    }

    // ---- settings wiring ----
    @Test void immersiveToggleDefaultsOffAndRoundTrips() {
        SettingsLogic.Values defaults = SettingsLogic.Values.defaults();
        assertFalse(defaults.immersiveRenderScaling());
        assertFalse(SettingsLogic.getBool(defaults, "immersive_render_scaling"));
        SettingsLogic.Values on = SettingsLogic.withBool(
                defaults, "immersive_render_scaling", true);
        assertTrue(on.immersiveRenderScaling());
        assertEquals(1, SettingsLogic.changedCount(on));
        assertEquals("immersive-render",
                SettingsLogic.byId("immersive_render_scaling").gateModule());
    }
}
