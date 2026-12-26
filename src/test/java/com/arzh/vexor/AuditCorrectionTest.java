package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;

import com.arzh.vexor.config.ConfigWriteLogic;
import com.arzh.vexor.core.ModuleRegistry;
import com.arzh.vexor.diagnostics.MixinDiagnostics;
import com.arzh.vexor.feature.adaptive.AdaptiveLogic;
import com.arzh.vexor.feature.adaptive.PresetLogic;
import com.arzh.vexor.feature.compat.CompatLogic;
import com.arzh.vexor.feature.culling.OcclusionBudget;
import com.arzh.vexor.feature.culling.OcclusionLogic;
import com.arzh.vexor.feature.world.WorldgenLogic;
import com.arzh.vexor.feature.xp.XpMergeLogic;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Audit-correction tests: pure logic only, runtime remains NOT_RUN. */
class AuditCorrectionTest {

    @Test void xpInvalidCountsAndOverflowRejected() {
        assertEquals(300, XpMergeLogic.totalValue(100, 3, 1000));
        assertEquals(-1, XpMergeLogic.totalValue(100, 0, 1000));   // count <= 0
        assertEquals(-1, XpMergeLogic.totalValue(100, -2, 1000));
        assertEquals(-1, XpMergeLogic.totalValue(0, 3, 1000));     // value <= 0
        assertEquals(-1, XpMergeLogic.totalValue(-5, 3, 1000));
        assertEquals(-1, XpMergeLogic.totalValue(600, 2, 1000));   // over cap
        assertEquals(-1, XpMergeLogic.totalValue(Integer.MAX_VALUE, 2, Integer.MAX_VALUE));
        assertEquals(-1, XpMergeLogic.totalValue(100, 3, 0));
        // Non-finite positions never form a group.
        var orbs = List.of(
                new XpMergeLogic.Orb(0, Double.NaN, 0, 0, 100),
                new XpMergeLogic.Orb(1, 0, 0, 0, 100),
                new XpMergeLogic.Orb(2, 1, 0, 0, 100));
        var groups = XpMergeLogic.plan(orbs, 2.0, 1000, 64);
        assertEquals(1, groups.size());
        assertEquals(Set.of(1, 2), Set.copyOf(groups.get(0).memberIndexes()));
    }

    @Test void xpScanCursorBoundIsTotalIteration() {
        // Superseded offset scan (P1-5): bound is total next() calls.
        var cursor = new XpMergeLogic.ScanCursor<Integer>();
        java.util.List<Integer> all = new java.util.ArrayList<>();
        for (int i = 0; i < 20000; i++) all.add(i);
        var w = cursor.scanWindow(all::iterator, 8192, 512,
                i -> java.util.Optional.empty());
        assertEquals(8192, w.iterated());
    }

    @Test void occlusionBudgetRotatingPriorityPreventsStarvation() {
        OcclusionBudget budget = new OcclusionBudget(4, 8_000_000L);
        long t = 0;
        // Window 0: priority slot 0. Non-priority ids share half the cap (2).
        assertTrue(budget.tryAcquire(1, t));
        assertTrue(budget.tryAcquire(2, t));
        assertFalse(budget.tryAcquire(3, t)); // non-priority reserve reached
        assertTrue(budget.tryAcquire(16, t)); // slot 0 priority still admitted
        assertTrue(budget.tryAcquire(32, t));
        assertFalse(budget.tryAcquire(48, t)); // cap reached: fail open
        // Entity 3 (slot 3) gets its priority window 3 windows later and is
        // admitted even after non-priority callers filled their reserve.
        t += 3 * 8_000_000L;
        assertTrue(budget.tryAcquire(4, t)); // advances to window 3
        assertEquals(3, budget.prioritySlot());
        assertTrue(budget.tryAcquire(5, t));
        assertFalse(budget.tryAcquire(6, t));
        assertTrue(budget.tryAcquire(3, t)); // starved entity now admitted
        // Every slot becomes priority within SLOTS windows.
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < OcclusionBudget.SLOTS; i++) {
            t += 8_000_000L;
            budget.tryAcquire(0, t);
            seen.add(budget.prioritySlot());
        }
        assertEquals(OcclusionBudget.SLOTS, seen.size());
    }

    @Test void occlusionFlatSamplesMatchAllocatingForm() {
        double[] flat = new double[OcclusionLogic.SAMPLE_COUNT * 3];
        int n = OcclusionLogic.fillSamples(flat, 10.2, 64, 0.2, 10.8, 66, 0.8);
        assertEquals(OcclusionLogic.SAMPLE_COUNT, n);
        OcclusionLogic.BlockProbe wall = (x, y, z) -> x == 5
                ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE : OcclusionLogic.BlockKind.OPEN;
        assertTrue(OcclusionLogic.allSamplesBlockedFlat(wall, 0.5, 65, 0.5, flat, n));
        assertFalse(OcclusionLogic.allSamplesBlockedFlat(wall, 0.5, 65, 0.5, flat, 0));
        assertFalse(OcclusionLogic.allSamplesBlockedFlat(null, 0.5, 65, 0.5, flat, n));
    }

    @Test void configDebouncePerFieldOnly() {
        ConfigWriteLogic.Debouncer d = new ConfigWriteLogic.Debouncer();
        d.mark("entity_draw_distance", 1000);
        d.mark("entity_draw_distance", 1200); // drag refreshes quiet timer
        d.mark("hide_popups", 1000);
        assertEquals(List.of("hide_popups"), d.drainDue(1400, 400));
        assertTrue(d.isDirty("entity_draw_distance"));
        assertEquals(List.of(), d.drainDue(1500, 400));
        assertEquals(List.of("entity_draw_distance"), d.drainDue(1600, 400));
        assertEquals(0, d.dirtyCount());
        d.mark("particle_cap", 2000);
        assertEquals(List.of("particle_cap"), d.drainAll()); // close flush
        d.mark(null, 0);
        d.mark(" ", 0);
        assertEquals(0, d.dirtyCount());
    }

    @Test void compatTomlAgreesWithCompatLogic() throws Exception {
        String toml = Files.readString(
                Path.of("src/main/resources/META-INF/neoforge.mods.toml"));
        Set<String> incompatible = new HashSet<>();
        for (String block : toml.split("\\[\\[dependencies\\.vexor\\]\\]")) {
            Matcher id = Pattern.compile("modId=\"([^\"]+)\"").matcher(block);
            Matcher type = Pattern.compile("type=\"([^\"]+)\"").matcher(block);
            if (id.find() && type.find() && type.group(1).equals("incompatible")) {
                incompatible.add(id.group(1));
            }
        }
        // Loader metadata == HARD list exactly; overlaps never loader-blocked.
        assertEquals(CompatLogic.hardIncompatibleModIds(), incompatible);
        for (String overlap : CompatLogic.overlapModIds()) {
            assertFalse(incompatible.contains(overlap), overlap);
        }
        assertFalse(Pattern.compile("(?m)^\\s*provides\\s*=").matcher(toml).find());
        assertTrue(toml.contains("version=\"0.5.1-rc6\""));
        // Overlap gating map.
        assertEquals(Set.of("entity-occlusion", "distance-culling", "extra-culling", "immersive-render",
                        "xp-orb-merge", "small-skips", "popups-weather", "particle-cap"),
                CompatLogic.gatedModulesIn(List.of("entityculling", "clumps",
                        "badoptimizations", "someother mod")));
        assertTrue(CompatLogic.gatedModulesIn(List.of("sodium")).isEmpty());
    }

    @Test void adaptiveScoringModEvalDiffUndo() {
        // Per-mod heuristic categories + weights.
        assertEquals(AdaptiveLogic.ModCategory.RENDERER,
                AdaptiveLogic.evaluateMod("sodium", "Sodium").category());
        assertEquals(0, AdaptiveLogic.evaluateMod("vexor", "VEXOR").loadPoints());
        assertEquals(AdaptiveLogic.ModCategory.LIBRARY,
                AdaptiveLogic.evaluateMod("cloth-config", "Cloth Config").category());
        int weighted = AdaptiveLogic.weightedModCount(List.of(
                AdaptiveLogic.evaluateMod("a", "A"),
                AdaptiveLogic.evaluateMod("b", "B")));
        assertEquals(2, weighted);
        // Recommendation mapping.
        var weak = AdaptiveLogic.evaluate(2, 2048, 0, 200);
        assertEquals(PresetLogic.Preset.BEST_FPS,
                AdaptiveLogic.recommend(PresetLogic.Preset.BALANCED, weak));
        assertEquals(PresetLogic.Preset.BEST_LOOK,
                AdaptiveLogic.recommend(PresetLogic.Preset.BEST_LOOK, weak));
        assertEquals("Fastest", PresetLogic.Preset.BEST_FPS.displayName());
        assertEquals("Best Video", PresetLogic.Preset.BEST_LOOK.displayName());
        assertEquals(PresetLogic.Preset.BEST_LOOK,
                PresetLogic.parse("best video").orElseThrow());
        assertEquals(PresetLogic.Preset.BEST_FPS,
                PresetLogic.parse("fastest").orElseThrow());
        // Diff only lists changed fields; undo snapshot round-trips.
        var current = AdaptiveLogic.snapshotFor(PresetLogic.Preset.BALANCED);
        var fastest = AdaptiveLogic.snapshotFor(PresetLogic.Preset.BEST_FPS);
        List<AdaptiveLogic.Change> diff = AdaptiveLogic.diff(current, fastest);
        assertTrue(diff.stream().anyMatch(c -> c.fieldId().equals("entity_draw_distance")
                && c.before().equals("80 blocks") && c.after().equals("48 blocks")));
        assertTrue(diff.stream().noneMatch(c -> c.fieldId().equals("hide_behind_walls")));
        assertTrue(AdaptiveLogic.diff(current, current).isEmpty());
        assertEquals(current, AdaptiveLogic.ConfigSnapshot.fromMap(current.toMap()));
        assertNull(AdaptiveLogic.ConfigSnapshot.fromMap(Map.of("hide_backs", "yes")));
        assertNull(AdaptiveLogic.ConfigSnapshot.fromMap(null));
    }

    @Test void worldgenBoundIsDeferrableOnly() {
        WorldgenLogic.Policy p = WorldgenLogic.Policy.of(true, true, 4, 5_000_000L, 2);
        assertEquals(1, p.workerSlots());
        assertEquals(2, p.queueCapacity());
        // Deferrable admissions respect the bound: in-flight full -> only
        // the single progress task.
        var full = WorldgenLogic.decide(p, WorldgenLogic.Load.of(10, 0, 2, 0));
        assertEquals(1, full.admitted());
        assertEquals(WorldgenLogic.Reason.PROGRESS_GUARANTEE, full.reason());
        // Urgent work deliberately exceeds the bound (docs say so).
        var urgent = WorldgenLogic.decide(p, WorldgenLogic.Load.of(10, 5, 2, 0));
        assertEquals(5, urgent.admitted());
        // Vanilla pace (parity unproven) admits everything pending.
        var vanilla = WorldgenLogic.decide(WorldgenLogic.Policy.defaults(),
                WorldgenLogic.Load.of(50, 0, 0, 0));
        assertEquals(50, vanilla.admitted());
        assertTrue(WorldgenLogic.explain(p).contains("may exceed"));
    }

    @Test void registryReportsDisabledReasons() {
        ModuleRegistry r = new ModuleRegistry();
        for (String id : List.of("core", "particle-cap", "adaptive")) {
            r.register(new ModuleRegistry.VexorModule() {
                public String id() { return id; }
                public ModuleRegistry.Side side() { return ModuleRegistry.Side.BOTH; }
                public boolean core() { return id.equals("core"); }
                public void init() {}
            });
        }
        r.initAll(ModuleRegistry.Side.CLIENT,
                Map.of("particle-cap", "safe mode", "adaptive", "safe mode"));
        assertEquals(ModuleRegistry.State.READY, r.status("core").state());
        assertEquals(ModuleRegistry.State.DISABLED, r.status("particle-cap").state());
        assertEquals("safe mode", r.status("particle-cap").reason());
        assertEquals("safe mode", r.status("adaptive").reason());
    }

    @Test void mixinDiagnosticsLogOnceAndSummary() {
        MixinDiagnostics.resetForTests();
        assertEquals(8, MixinDiagnostics.EXPECTED.size());
        assertTrue(MixinDiagnostics.markApplied("ParticleEngineMixin"));
        assertFalse(MixinDiagnostics.markApplied("ParticleEngineMixin"));
        assertTrue(MixinDiagnostics.notYetObserved().contains("TutorialMixin"));
        assertTrue(MixinDiagnostics.summaryLine().contains("observed 1/8"));
        MixinDiagnostics.resetForTests();
        assertEquals(8, MixinDiagnostics.notYetObserved().size());
    }
}
