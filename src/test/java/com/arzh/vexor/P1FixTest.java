package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;

import com.arzh.vexor.config.ConfigWriteLogic;
import com.arzh.vexor.feature.adaptive.AdaptiveLogic;
import com.arzh.vexor.feature.adaptive.PresetLogic;
import com.arzh.vexor.feature.culling.OcclusionBudget;
import com.arzh.vexor.feature.culling.OcclusionLogic;
import com.arzh.vexor.feature.xp.XpMergeLogic;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Agent-2 review P1-1..P1-9 fixes: pure logic + source-level wiring
 * checks. Runtime remains NOT_RUN; nothing here boots the game.
 */
class P1FixTest {

    // P1-2: Balanced applies the recommendation, not literal Balanced.
    @Test void balancedResolvesToRecommendation() {
        assertEquals(PresetLogic.Preset.BEST_FPS,
                AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BALANCED, PresetLogic.Preset.BEST_FPS));
        assertEquals(PresetLogic.Preset.BEST_LOOK,
                AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BALANCED, PresetLogic.Preset.BEST_LOOK));
        assertEquals(PresetLogic.Preset.BALANCED,
                AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BALANCED, PresetLogic.Preset.BALANCED));
        assertEquals(PresetLogic.Preset.BALANCED,
                AdaptiveLogic.resolveEffectivePreset(PresetLogic.Preset.BALANCED, null));
        // Fastest / Best Video are exact, recommendation ignored.
        assertEquals(PresetLogic.Preset.BEST_FPS,
                AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BEST_FPS, PresetLogic.Preset.BEST_LOOK));
        assertEquals(PresetLogic.Preset.BEST_LOOK,
                AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BEST_LOOK, PresetLogic.Preset.BEST_FPS));
        // Weak machine: Balanced diff must equal Fastest values.
        var weak = AdaptiveLogic.evaluate(2, 2048, 0, 200);
        var rec = AdaptiveLogic.recommend(PresetLogic.Preset.BALANCED, weak);
        assertEquals(PresetLogic.Preset.BEST_FPS, rec);
        assertEquals(AdaptiveLogic.snapshotFor(PresetLogic.Preset.BEST_FPS),
                AdaptiveLogic.snapshotFor(AdaptiveLogic.resolveEffectivePreset(
                        PresetLogic.Preset.BALANCED, rec)));
    }

    // P1-3: staged expiry + undo restricted to applied fields, no clobber.
    @Test void stagedExpiryAndUndoPlan() {
        long t0 = 1_000_000L;
        assertFalse(AdaptiveLogic.stagedExpired(t0, t0));
        assertFalse(AdaptiveLogic.stagedExpired(t0, t0 + AdaptiveLogic.STAGED_TTL_MS));
        assertTrue(AdaptiveLogic.stagedExpired(t0, t0 + AdaptiveLogic.STAGED_TTL_MS + 1));
        assertTrue(AdaptiveLogic.stagedExpired(t0, t0 - 1)); // clock backwards
        assertTrue(AdaptiveLogic.stagedExpired(0, t0));

        var before = new AdaptiveLogic.ConfigSnapshot(true, 80, 80, true, true, true, true);
        var applied = new AdaptiveLogic.ConfigSnapshot(true, 48, 48, true, false, true, true);
        // User manually changed entity distance after apply; others untouched.
        var current = new AdaptiveLogic.ConfigSnapshot(true, 64, 48, true, false, true, true);
        var plan = AdaptiveLogic.undoPlan(
                List.of("entity_draw_distance", "block_entity_draw_distance",
                        "show_rain_and_snow"),
                applied, current);
        assertEquals(List.of("block_entity_draw_distance", "show_rain_and_snow"),
                plan.restoreFieldIds());
        assertEquals(List.of("entity_draw_distance"), plan.skippedFieldIds());
        // Fields the apply never changed are never in the plan.
        assertFalse(plan.restoreFieldIds().contains("hide_behind_walls"));
        assertEquals(before.entityDrawDistance(), 80);
    }

    @Test void undoSnapshotRangeValidated() {
        Map<String, String> ok = new java.util.HashMap<>(
                new AdaptiveLogic.ConfigSnapshot(true, 80, 80, true, true, true, true)
                        .toMap());
        assertNotNull(AdaptiveLogic.ConfigSnapshot.fromMap(ok));
        ok.put("entity_draw_distance", "999999");
        assertNull(AdaptiveLogic.ConfigSnapshot.fromMap(ok));
        ok.put("entity_draw_distance", "-999999");
        assertNull(AdaptiveLogic.ConfigSnapshot.fromMap(ok));
    }

    // P1-4: failed writes stay dirty and retry; success removes.
    @Test void debouncerRetryAfterFailure() {
        ConfigWriteLogic.Debouncer d = new ConfigWriteLogic.Debouncer();
        d.mark("entity_draw_distance", 1000);
        assertEquals(List.of(), d.dueFields(1200, 400));
        assertEquals(List.of("entity_draw_distance"), d.dueFields(1400, 400));
        // dueFields does not remove: failure keeps it dirty for retry.
        d.markFailed("entity_draw_distance", 1400);
        assertTrue(d.isDirty("entity_draw_distance"));
        assertEquals(List.of(), d.dueFields(1500, 400)); // retry after delay
        assertEquals(List.of("entity_draw_distance"), d.dueFields(1800, 400));
        d.remove("entity_draw_distance"); // verified save
        assertEquals(0, d.dirtyCount());
        assertEquals(List.of(), d.dueFields(99999, 400));
    }

    // P1-5/R3-01: XP scan iterates at most budget entities total, no wrap,
    // and the cursor reaches the tail on later passes.
    @Test void xpScanCursorTrueBoundAndRotation() {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) all.add(i);
        var cursor = new XpMergeLogic.ScanCursor<Integer>();
        AtomicInteger maxSeen = new AtomicInteger(-1);
        for (int pass = 0; pass < 20; pass++) {
            var w = cursor.scanWindow(all::iterator, 8192, 512, i -> {
                maxSeen.accumulateAndGet(i, Math::max);
                return Optional.empty();
            });
            assertTrue(w.iterated() <= 8192, "pass " + pass + " iterated " + w.iterated());
        }
        assertEquals(99_999, maxSeen.get()); // tail reached, no starvation

        // R3-01: NO wrap inside one window (wrap re-matched orbs and
        // duplicated XP). Cursor near end: window ends at exhaustion,
        // iterated == remaining tail only, next pass starts fresh.
        List<Integer> twentyK = all.subList(0, 20_000);
        var c2 = new XpMergeLogic.ScanCursor<Integer>();
        c2.scanWindow(twentyK::iterator, 19_512, 512, i -> Optional.empty());
        AtomicInteger iteratedCount = new AtomicInteger();
        var w2 = c2.scanWindow(twentyK::iterator, 8192, 512, i -> {
            iteratedCount.incrementAndGet();
            return Optional.empty();
        });
        assertEquals(488, w2.iterated());
        assertEquals(488, iteratedCount.get());
        var w2b = c2.scanWindow(twentyK::iterator, 8192, 512,
                i -> Optional.empty());
        assertEquals(8192, w2b.iterated()); // fresh pass from head

        // Empty iterable: no infinite wrap.
        var c3 = new XpMergeLogic.ScanCursor<Integer>();
        var w3 = c3.scanWindow(() -> List.<Integer>of().iterator(), 8192, 512,
                i -> Optional.of(i));
        assertEquals(0, w3.iterated());
        assertTrue(w3.matched().isEmpty());

        // Matched cap stops iteration early.
        var c4 = new XpMergeLogic.ScanCursor<Integer>();
        var w4 = c4.scanWindow(all::iterator, 8192, 3, Optional::of);
        assertEquals(3, w4.matched().size());
        assertEquals(3, w4.iterated());
    }

    // P1-7: voxel-probe budget bounds total probes and fails open.
    @Test void occlusionVoxelBudgetFailsOpen() {
        double[] flat = new double[OcclusionLogic.SAMPLE_COUNT * 3];
        int n = OcclusionLogic.fillSamples(flat, 10.2, 64, 0.2, 10.8, 66, 0.8);
        AtomicInteger probes = new AtomicInteger();
        OcclusionLogic.BlockProbe wall = (x, y, z) -> {
            probes.incrementAndGet();
            return x == 5 ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE
                    : OcclusionLogic.BlockKind.OPEN;
        };
        int[] budget = {1000};
        assertTrue(OcclusionLogic.allSamplesBlockedFlatBudgeted(
                wall, 0.5, 65, 0.5, flat, n, budget));
        assertTrue(probes.get() <= 1000);
        assertEquals(1000 - probes.get(), budget[0]);

        // Tiny budget: probes never exceed it and result fails open.
        probes.set(0);
        int[] tiny = {3};
        assertFalse(OcclusionLogic.allSamplesBlockedFlatBudgeted(
                wall, 0.5, 65, 0.5, flat, n, tiny));
        assertTrue(probes.get() <= 3, "probes=" + probes.get());
        assertEquals(0, tiny[0]);

        // Zero / missing budget fails open without probing.
        probes.set(0);
        assertFalse(OcclusionLogic.allSamplesBlockedFlatBudgeted(
                wall, 0.5, 65, 0.5, flat, n, new int[] {0}));
        assertFalse(OcclusionLogic.allSamplesBlockedFlatBudgeted(
                wall, 0.5, 65, 0.5, flat, n, null));
        assertEquals(0, probes.get());
    }

    @Test void occlusionBudgetWindowIndexAdvances() {
        OcclusionBudget b = new OcclusionBudget(48, 8_000_000L);
        assertTrue(b.tryAcquire(0, 0));
        long w0 = b.windowIndex();
        assertTrue(b.tryAcquire(0, 8_000_000L));
        assertTrue(b.windowIndex() > w0);
        assertEquals(8_000_000L, b.windowNanos());
    }

    // Source-level wiring checks for the non-pure P1s (gate in engine,
    // honest persist, mixin fast path, per-window naming, CI by SHA).
    @Test void wiringChecks() throws Exception {
        String engine = read("src/main/java/com/arzh/vexor/feature/adaptive/AdaptiveEngine.java");
        assertTrue(engine.contains("moduleAllowed(MODULE_ID)"), "P1-1 gate in engine");
        assertTrue(engine.contains("resolveEffectivePreset"), "P1-2 Balanced mapping");
        assertTrue(engine.contains("stagedExpired"), "P1-3 expiry");
        assertTrue(engine.contains("plan.before()"), "P1-3 exact staged diff");
        assertTrue(engine.contains("cancelStaged"), "P1-3 cancel on close");

        String config = read("src/main/java/com/arzh/vexor/config/VexorConfig.java");
        assertTrue(config.contains("pendingPersistFields"), "P1-4 retry queue");
        assertTrue(config.contains("spec.isLoaded()"), "P1-4 loaded check");
        assertTrue(config.contains("retryPendingPersists"), "P1-4 retry");

        String xp = read("src/main/java/com/arzh/vexor/feature/xp/XpOrbMerger.java");
        assertTrue(xp.contains("ScanCursor"), "P1-5 cursor scan");
        assertFalse(xp.contains("nextScanOffset"), "P1-5 offset scan gone");
        assertTrue(xp.contains("dimension().location()"), "P1-5 dimension desync");

        for (String mixin : List.of("EntityRenderDispatcherMixin",
                "BlockEntityRenderDispatcherMixin", "ParticleEngineMixin",
                "AbstractClientPlayerMixin", "TutorialMixin",
                "ToastComponentMixin", "LevelRendererMixin")) {
            String src = read("src/main/java/com/arzh/vexor/mixin/" + mixin + ".java");
            assertTrue(src.contains("if (!vexor$observed)"), "P1-6 fast path " + mixin);
        }

        String culling = read("src/main/java/com/arzh/vexor/feature/culling/ClientCulling.java");
        assertTrue(culling.contains("MAX_OCCLUSION_CHECKS_PER_8MS_WINDOW"), "P1-7 relabel");
        assertFalse(culling.contains("PER_FRAME"), "P1-7 no per-frame claim");
        assertTrue(culling.contains("MAX_OCCLUSION_VOXEL_PROBES_PER_8MS_WINDOW"),
                "P1-7 voxel budget");
        assertTrue(culling.contains("OCCLUSION_MAX_DISTANCE_SQ"), "P1-7 range cap");

        String workflow = read(".github/workflows/build.yml");
        assertTrue(workflow.contains("tarball/${{ github.sha }}"), "P1-8 tarball by SHA");
        assertFalse(workflow.contains("tarball/${{ github.ref_name }}"),
                "P1-8 no tarball by ref name");
        assertTrue(workflow.contains("VEXOR_COMMIT"), "P1-8 commit binding env");
        String gradle = read("build.gradle");
        assertTrue(gradle.contains("commit="), "P1-8 verify-jar commit stamp");
        assertTrue(gradle.contains("ci_run_id="), "P1-8 verify-jar run stamp");
        assertTrue(gradle.contains("0.5.0-rc5"), "version rc4");

        String provenance = read("PROVENANCE.md");
        assertTrue(provenance.contains("T3"), "P1-9 exposure graded");
        assertTrue(provenance.contains("Section 7.4"), "P1-9 eligibility recorded");
    }

    private static String read(String path) throws Exception {
        return Files.readString(Path.of(path));
    }
}
