package com.arzh.vexor.chronicextra;

import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Section;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChronicExtraScreenModelTest {

    @Test void fourSectionsAllHaveRows() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        assertEquals(4, Section.values().length);
        for (Section s : Section.values()) {
            assertFalse(ChronicExtraScreenModel.rows(s, o).isEmpty(), s.title);
        }
        assertTrue(ids(Section.PERFORMANCE, o).containsAll(
                List.of("chronicx_mode", "workers", "upload_budget")));
        assertTrue(ids(Section.MEMORY, o).containsAll(
                List.of("brain_enabled", "brain_observe_only", "heap_budget",
                        "derived_cache", "disk_cache")));
        assertTrue(ids(Section.COMPATIBILITY, o).contains("safe_mode"));
        assertTrue(ids(Section.DIAGNOSTICS, o).containsAll(
                List.of("overlay_enabled", "diagnostics_verbose", "diagnostics_refresh")));
    }

    @Test void safeModeOverridesWithoutRewritingStoredSettings() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        o.chronicx.mode = "suppress";
        o.chronicx.workerThreads = 4;
        o.memory.brainObserveOnly = false;
        assertEquals("suppress", o.effectiveChronicXMode());

        assertTrue(ChronicExtraScreenModel.activate("safe_mode", o).changed());
        assertTrue(o.safeMode());
        assertEquals("off", o.effectiveChronicXMode());
        assertEquals(1, o.effectiveWorkerThreads());
        assertTrue(o.effectiveBrainObserveOnly());
        // Stored settings untouched: turning safe mode off restores them.
        assertEquals("suppress", o.chronicx.mode);
        assertEquals(4, o.chronicx.workerThreads);
        assertFalse(o.memory.brainObserveOnly);

        ChronicExtraScreenModel.activate("safe_mode", o);
        assertEquals("suppress", o.effectiveChronicXMode());
        assertEquals(4, o.effectiveWorkerThreads());
        assertFalse(o.effectiveBrainObserveOnly());
    }

    @Test void cyclesWrapAndRestartFlagsAreHonest() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        assertTrue(ChronicExtraScreenModel.activate("chronicx_mode", o).requiresRestart());
        assertEquals("observe", o.chronicx.mode);
        ChronicExtraScreenModel.activate("chronicx_mode", o);
        assertEquals("off", o.chronicx.mode);
        ChronicExtraScreenModel.activate("chronicx_mode", o);
        assertEquals("suppress", o.chronicx.mode);

        for (int i = 0; i < 5; i++) ChronicExtraScreenModel.activate("workers", o);
        assertEquals(0, o.chronicx.workerThreads);

        assertFalse(ChronicExtraScreenModel.activate("weather", o).requiresRestart());
        assertFalse(o.extra.weatherRender);
        // Screen-handled and unknown rows change nothing in the model.
        assertFalse(ChronicExtraScreenModel.activate("vanilla_clouds", o).changed());
        assertFalse(ChronicExtraScreenModel.activate("nope", o).changed());
    }

    @Test void memoryDefaultsMatchSuiteDefaultsAndSanitizeClamps() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        assertTrue(o.memory.brainEnabled);
        assertTrue(o.effectiveBrainObserveOnly());
        assertEquals("BALANCED", o.memory.brainAggressiveness);
        assertEquals(0, o.memory.heapBudgetMb);
        assertEquals(32, o.memory.derivedCacheMb);
        assertTrue(o.memory.diskCacheEnabled);
        assertFalse(o.safeMode());

        o.memory = null;
        o.compatibility = null;
        o.diagnostics = null;
        o.chronicx.mode = "bogus";
        o.sanitize();
        assertNotNull(o.memory);
        assertNotNull(o.compatibility);
        assertNotNull(o.diagnostics);
        assertEquals("suppress", o.chronicx.mode);

        o.memory.derivedCacheMb = 9999;
        o.memory.heapBudgetMb = -1;
        o.memory.brainAggressiveness = "wild";
        o.sanitize();
        assertEquals(256, o.memory.derivedCacheMb);
        assertEquals(0, o.memory.heapBudgetMb);
        assertEquals("BALANCED", o.memory.brainAggressiveness);
    }

    @Test void diagnosticsLinesCoverWorkersQueuesMemoryCache() {
        DiagnosticsSnapshot snap = new DiagnosticsSnapshot(
                true, "suppress", "off", 0, 1, "WATCH", 42, true, false,
                512L * 1024 * 1024, 2048L * 1024 * 1024, 7, 3, 9, 2,
                4L * 1024 * 1024, 16L * 1024 * 1024, 32L * 1024 * 1024,
                java.util.Map.of("ChronicDerived",
                        new com.arzh.vexor.chroniccache.CacheMetrics(
                                90, 10, 5, 1, 0, 16L * 1024 * 1024,
                                32L * 1024 * 1024, 12, 4096)),
                5, 2L * 1024 * 1024, 11, 8L * 1024 * 1024, 256L * 1024 * 1024);
        String text = String.join("\n", snap.lines(true));
        assertTrue(text.contains("Safe mode: ON"));
        assertTrue(text.contains("workers=1"));
        assertTrue(text.contains("WATCH score=42"));
        assertTrue(text.contains("Heap: 512 / 2048 MB"));
        assertTrue(text.contains("meshing=7"));
        assertTrue(text.contains("load=3 (peak 9)"));
        assertTrue(text.contains("Cache: 16 / 32 MB"));
        assertTrue(text.contains("Disk cache: 11 entries"));
        assertTrue(text.contains("ChronicDerived"));
        // Non-verbose hides per-cache lines; collect() never throws.
        assertFalse(String.join("\n", snap.lines(false)).contains("ChronicDerived"));
        assertNotNull(DiagnosticsSnapshot.collect(ChronicExtraOptions.defaults()));
    }

    private static List<String> ids(Section s, ChronicExtraOptions o) {
        return ChronicExtraScreenModel.rows(s, o).stream()
                .map(ChronicExtraScreenModel.Row::id).toList();
    }
}
