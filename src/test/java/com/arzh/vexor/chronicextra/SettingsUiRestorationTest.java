package com.arzh.vexor.chronicextra;

import com.arzh.chronicx.gui.GuiLayout;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Activation;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Metadata;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Row;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Section;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 26.6 settings-UI restoration guards: the restored screen is a new
 * presentation over the same model, so no setting may be dropped or
 * duplicated across categories, defaults must not move, and the
 * restart-required flags the screen shows must match what activating a
 * row actually reports. Layout assertions cover the pure scrollbar/row
 * math in {@link GuiLayout} that the screen layer draws with.
 */
class SettingsUiRestorationTest {

    /** Every row id the 26.5 screen exposed; none may vanish in 26.6. */
    private static final Set<String> REQUIRED_ROW_IDS = Set.of(
            // Performance
            "chronicx_mode", "workers", "upload_budget", "snapshot_budget",
            "entity_distance", "spawn_chunks", "leaves", "vignette",
            "weather", "hide_toasts", "vanilla_render_distance",
            "vanilla_particles", "vanilla_clouds",
            // Memory
            "brain_enabled", "brain_observe_only", "brain_aggressiveness",
            "heap_budget", "derived_cache", "disk_cache",
            // Compatibility
            "safe_mode", "compat_effective", "compat_fallback",
            "compat_incompatible", "compat_override",
            // Diagnostics
            "overlay_enabled", "overlay_corner", "overlay_scale",
            "overlay_cpu", "overlay_memory",
            "diagnostics_verbose", "diagnostics_refresh");

    /** Rows read at startup in 26.5; they must stay restart-required. */
    private static final Set<String> RESTART_REQUIRED_IDS = Set.of(
            "chronicx_mode", "workers", "upload_budget", "snapshot_budget",
            "brain_enabled", "brain_observe_only", "brain_aggressiveness",
            "heap_budget", "derived_cache", "disk_cache", "safe_mode");

    /** Rows that took effect live in 26.5; they must not gain a restart. */
    private static final Set<String> LIVE_IDS = Set.of(
            "entity_distance", "spawn_chunks", "leaves", "vignette",
            "weather", "hide_toasts", "overlay_enabled", "overlay_corner",
            "overlay_scale", "overlay_cpu", "overlay_memory",
            "diagnostics_verbose");

    private static Map<String, Row> allRowsById() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        Map<String, Row> byId = new HashMap<>();
        for (Section section : Section.values()) {
            List<Row> rows = ChronicExtraScreenModel.rows(section, o);
            assertFalse(rows.isEmpty(), "empty category: " + section.title);
            for (Row row : rows) {
                assertEquals(section, row.section(),
                        "row " + row.id() + " filed under wrong category");
                assertFalse(row.id().isBlank(), "blank row id in " + section.title);
                assertFalse(row.label().isBlank(), "blank label for " + row.id());
                assertNull(byId.put(row.id(), row),
                        "row " + row.id() + " appears in more than one category");
            }
        }
        return byId;
    }

    @Test void everySettingInExactlyOneCategoryAndNoneDropped() {
        Map<String, Row> byId = allRowsById();
        assertTrue(byId.keySet().containsAll(REQUIRED_ROW_IDS),
                "settings dropped by the restored UI: "
                        + difference(REQUIRED_ROW_IDS, byId.keySet()));
        // Category titles are what the tabs show; keep them distinct.
        Set<String> titles = new HashSet<>();
        for (Section section : Section.values()) {
            assertFalse(section.title.isBlank());
            assertTrue(titles.add(section.title),
                    "duplicate category title: " + section.title);
        }
    }

    @Test void defaultsSnapshotUnchanged() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();

        assertEquals(ChronicExtraOptions.LeavesQuality.DEFAULT,
                o.quality.leavesQuality);
        assertTrue(o.quality.enableVignette);

        assertFalse(o.performance.disableSpawnChunks);
        assertEquals(80, o.performance.entityRenderDistance);

        assertTrue(o.overlay.enabled);
        assertEquals(ChronicExtraOptions.OverlaySettings.Corner.TOP_RIGHT,
                o.overlay.corner);
        assertEquals(100, o.overlay.scalePercent);
        assertTrue(o.overlay.showCpu);
        assertTrue(o.overlay.showMemory);

        assertFalse(o.extra.hideToasts);
        assertTrue(o.extra.weatherRender);

        assertEquals("suppress", o.chronicx.mode);
        assertEquals(0, o.chronicx.workerThreads); // 0 = auto
        assertEquals(4, o.chronicx.uploadBudgetMs);
        assertEquals(2, o.chronicx.snapshotBudgetMs);

        assertTrue(o.memory.brainEnabled);
        assertTrue(o.memory.brainObserveOnly);
        assertEquals("BALANCED", o.memory.brainAggressiveness);
        assertEquals(0, o.memory.heapBudgetMb); // 0 = auto
        assertEquals(32, o.memory.derivedCacheMb);
        assertTrue(o.memory.diskCacheEnabled);

        assertFalse(o.compatibility.safeMode);
        assertFalse(o.safeMode());
        assertFalse(o.diagnostics.verbose);

        // Effective values at defaults: stored values, no safe-mode override.
        assertEquals("suppress", o.effectiveChronicXMode());
        assertEquals(0, o.effectiveWorkerThreads());
        assertTrue(o.effectiveBrainObserveOnly());

        // Sanitizing fresh defaults is a no-op (nothing out of range).
        o.sanitize();
        assertEquals("suppress", o.chronicx.mode);
        assertEquals(0, o.chronicx.workerThreads);
        assertEquals(4, o.chronicx.uploadBudgetMs);
        assertEquals(2, o.chronicx.snapshotBudgetMs);
        assertEquals(80, o.performance.entityRenderDistance);
        assertEquals(32, o.memory.derivedCacheMb);
        assertEquals("BALANCED", o.memory.brainAggressiveness);
    }

    @Test void restartFlagsMatchActivationBehaviour() {
        Map<String, Row> byId = allRowsById();
        for (String id : RESTART_REQUIRED_IDS) {
            Row row = byId.get(id);
            assertNotNull(row, "missing restart-required row: " + id);
            assertTrue(row.requiresRestart(),
                    id + " must stay restart-required");
        }
        for (String id : LIVE_IDS) {
            Row row = byId.get(id);
            assertNotNull(row, "missing live row: " + id);
            assertFalse(row.requiresRestart(), id + " must stay live");
        }
        // The flag on the row (what the screen labels) and the flag in the
        // activation result (what the screen acts on) must agree, and
        // INFO/SCREEN rows must change nothing in the model.
        for (Row row : byId.values()) {
            Activation a = ChronicExtraScreenModel.activate(
                    row.id(), ChronicExtraOptions.defaults());
            if (row.actionable()) {
                assertTrue(a.changed(),
                        "actionable row changed nothing: " + row.id());
                assertEquals(row.requiresRestart(), a.requiresRestart(),
                        "restart flag mismatch for " + row.id());
            } else {
                assertFalse(a.changed(),
                        "non-actionable row mutated the model: " + row.id());
                assertFalse(a.requiresRestart(),
                        "non-actionable row claims restart: " + row.id());
            }
        }
    }

    @Test void metadataCoversEveryRowAndAgreesWithIt() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        for (Row row : ChronicExtraScreenModel.allRows(o)) {
            Metadata m = ChronicExtraScreenModel.metadata(row, o);
            assertNotNull(m, "no metadata for " + row.id());
            assertEquals(row.id(), m.id());
            assertEquals(row.section(), m.section(), row.id());
            assertEquals(row.kind(), m.kind(), row.id());
            assertEquals(row.requiresRestart(), m.requiresRestart(), row.id());
            assertFalse(m.name().isBlank(), row.id());
            assertFalse(m.tooltip().isBlank(), row.id());
            assertFalse(m.searchKeywords().isEmpty(), row.id());
            assertEquals(row.actionable(), m.resettable(), row.id());
            assertTrue(m.isDefault(),
                    row.id() + " must read as default at defaults");
            if (row.actionable()) {
                assertFalse(m.valueLabel().isBlank(), row.id());
                assertFalse(m.defaultValueLabel().isBlank(), row.id());
            }
            if (m.min() != null && m.max() != null) {
                assertTrue(m.min() <= m.max(), row.id());
            }
            if (m.step() != null) {
                assertTrue(m.step() > 0, row.id());
            }
        }
        assertNull(ChronicExtraScreenModel.metadata("nope", o));
        assertNull(ChronicExtraScreenModel.metadata((Row) null, o));
        assertNull(ChronicExtraScreenModel.metadata((String) null, o));
        // allRows is exactly the per-category rows concatenated, in order.
        int perSection = 0;
        for (Section section : Section.values()) {
            perSection += ChronicExtraScreenModel.rows(section, o).size();
        }
        assertEquals(perSection, ChronicExtraScreenModel.allRows(o).size());
        assertEquals(allRowsById().size(),
                ChronicExtraScreenModel.allRows(o).size());
    }

    @Test void resetRestoresDefaultsRowSectionAndAll() {
        for (Row row : ChronicExtraScreenModel.allRows(
                ChronicExtraOptions.defaults())) {
            ChronicExtraOptions o = ChronicExtraOptions.defaults();
            // Reset at default, and reset of INFO/SCREEN rows, is a no-op.
            assertFalse(ChronicExtraScreenModel.resetToDefault(row.id(), o)
                    .changed(), row.id());
            if (!row.actionable()) continue;
            ChronicExtraScreenModel.activate(row.id(), o);
            assertFalse(ChronicExtraScreenModel.metadata(row.id(), o).isDefault(),
                    row.id() + " still default after activation");
            Activation a = ChronicExtraScreenModel.resetToDefault(row.id(), o);
            assertTrue(a.changed(), row.id());
            assertEquals(row.requiresRestart(), a.requiresRestart(), row.id());
            assertTrue(ChronicExtraScreenModel.metadata(row.id(), o).isDefault(),
                    row.id() + " not back at default after reset");
        }
        assertFalse(ChronicExtraScreenModel.resetToDefault(
                "nope", ChronicExtraOptions.defaults()).changed());

        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        ChronicExtraScreenModel.activate("chronicx_mode", o);
        ChronicExtraScreenModel.activate("safe_mode", o);
        ChronicExtraScreenModel.activate("weather", o);
        ChronicExtraScreenModel.activate("overlay_scale", o);
        Activation all = ChronicExtraScreenModel.resetAll(o);
        assertTrue(all.changed());
        assertTrue(all.requiresRestart());
        assertEquals("suppress", o.chronicx.mode);
        assertFalse(o.safeMode());
        assertTrue(o.extra.weatherRender);
        assertEquals(100, o.overlay.scalePercent);
        // Second reset-all on a clean config changes nothing.
        assertFalse(ChronicExtraScreenModel.resetAll(o).changed());
    }

    @Test void searchMatchesNameKeywordsAndSection() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        for (Row row : ChronicExtraScreenModel.allRows(o)) {
            assertTrue(ChronicExtraScreenModel.matchesSearch(row, o, ""),
                    row.id());
            assertTrue(ChronicExtraScreenModel.matchesSearch(row, o, "  "),
                    row.id());
            assertFalse(ChronicExtraScreenModel.matchesSearch(
                    row, o, "zzqqxxyy"), row.id());
        }
        assertTrue(matches(o, "chronicx_mode", "renderer"));
        assertTrue(matches(o, "chronicx_mode", "PERFORMANCE renderer"));
        assertTrue(matches(o, "overlay_corner", "overlay corner"));
        assertFalse(matches(o, "chronicx_mode", "overlay corner"));
        assertTrue(matches(o, "safe_mode", "panic"));
        assertFalse(ChronicExtraScreenModel.matchesSearch(
                (Metadata) null, "renderer"));
    }

    @Test void reverseActivationWrapsBackwardsAndKeepsRestartFlags() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        ChronicExtraScreenModel.activateReverse("chronicx_mode", o);
        assertEquals("off", o.chronicx.mode);
        ChronicExtraScreenModel.activateReverse("chronicx_mode", o);
        assertEquals("observe", o.chronicx.mode);
        ChronicExtraScreenModel.activateReverse("chronicx_mode", o);
        assertEquals("suppress", o.chronicx.mode);

        ChronicExtraScreenModel.activateReverse("workers", o);
        assertEquals(4, o.chronicx.workerThreads);
        ChronicExtraScreenModel.activateReverse("overlay_scale", o);
        assertEquals(90, o.overlay.scalePercent);
        ChronicExtraScreenModel.activateReverse("weather", o);
        assertFalse(o.extra.weatherRender);

        for (Row row : ChronicExtraScreenModel.allRows(
                ChronicExtraOptions.defaults())) {
            Activation a = ChronicExtraScreenModel.activateReverse(
                    row.id(), ChronicExtraOptions.defaults());
            assertEquals(row.actionable(), a.changed(), row.id());
            if (row.actionable()) {
                assertEquals(row.requiresRestart(), a.requiresRestart(),
                        row.id());
            }
        }
        assertFalse(ChronicExtraScreenModel.activateReverse(
                "nope", ChronicExtraOptions.defaults()).changed());
    }

    private static boolean matches(ChronicExtraOptions o, String id,
                                   String query) {
        return ChronicExtraScreenModel.matchesSearch(
                ChronicExtraScreenModel.metadata(id, o), query);
    }

    @Test void layoutMathContentAndVisibleRows() {
        assertEquals(0, GuiLayout.contentHeight(0, 20, 4));
        assertEquals(20, GuiLayout.contentHeight(1, 20, 4));
        assertEquals(116, GuiLayout.contentHeight(5, 20, 4));
        assertEquals(100, GuiLayout.contentHeight(5, 20, 0));

        assertEquals(5, GuiLayout.visibleRowCount(116, 20, 4));
        assertEquals(4, GuiLayout.visibleRowCount(115, 20, 4));
        assertEquals(1, GuiLayout.visibleRowCount(20, 20, 4));
        assertEquals(0, GuiLayout.visibleRowCount(19, 20, 4));
        assertEquals(5, GuiLayout.visibleRowCount(100, 20, 0));
    }

    @Test void layoutMathScrollClampAndRowTop() {
        assertEquals(16, GuiLayout.maxScroll(116, 100));
        assertEquals(0, GuiLayout.maxScroll(100, 100));
        assertEquals(0, GuiLayout.maxScroll(80, 100));

        assertEquals(0, GuiLayout.clampScroll(-5, 116, 100));
        assertEquals(7, GuiLayout.clampScroll(7, 116, 100));
        assertEquals(16, GuiLayout.clampScroll(99, 116, 100));
        assertEquals(0, GuiLayout.clampScroll(99, 80, 100));

        assertEquals(0, GuiLayout.rowTop(0, 20, 4, 0));
        assertEquals(72, GuiLayout.rowTop(3, 20, 4, 0));
        assertEquals(62, GuiLayout.rowTop(3, 20, 4, 10));
    }

    @Test void layoutMathScrollbarThumb() {
        // Content fits: thumb fills the track and never moves.
        assertEquals(100, GuiLayout.thumbHeight(100, 80, 100));
        assertEquals(0, GuiLayout.thumbTop(100, 80, 100, 0));
        assertEquals(0, GuiLayout.thumbTop(100, 80, 100, 50));

        // Content twice the viewport: half-height thumb, full travel.
        assertEquals(50, GuiLayout.thumbHeight(100, 200, 100));
        assertEquals(0, GuiLayout.thumbTop(100, 200, 100, 0));
        assertEquals(25, GuiLayout.thumbTop(100, 200, 100, 50));
        assertEquals(50, GuiLayout.thumbTop(100, 200, 100, 100));
        // Scroll past the end clamps instead of overshooting the track.
        assertEquals(50, GuiLayout.thumbTop(100, 200, 100, 999));
        assertEquals(0, GuiLayout.thumbTop(100, 200, 100, -999));

        // Very long content: thumb bottoms out at the grabbable minimum.
        assertEquals(GuiLayout.MIN_THUMB_PX,
                GuiLayout.thumbHeight(100, 100_000, 100));
        int topAtMax = GuiLayout.thumbTop(100, 100_000, 100, 99_900);
        assertEquals(100 - GuiLayout.MIN_THUMB_PX, topAtMax);
    }

    @Test void layoutMathScrollToReveal() {
        // Already visible: no movement.
        assertEquals(0, GuiLayout.scrollToReveal(0, 20, 4, 100, 0));
        assertEquals(40, GuiLayout.scrollToReveal(2, 20, 4, 100, 40));
        // Below the viewport: scroll just enough to show the bottom edge.
        assertEquals(160, GuiLayout.scrollToReveal(10, 20, 4, 100, 0));
        // Above the viewport: scroll back to the row's top edge.
        assertEquals(0, GuiLayout.scrollToReveal(0, 20, 4, 100, 50));
        assertEquals(48, GuiLayout.scrollToReveal(2, 20, 4, 100, 90));
    }

    @Test void layoutMathRejectsInvalidDimensions() {
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.contentHeight(1, 0, 4));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.contentHeight(-1, 20, 4));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.contentHeight(1, 20, -1));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.visibleRowCount(0, 20, 4));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.maxScroll(116, 0));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.rowTop(-1, 20, 4, 0));
        assertThrows(IllegalArgumentException.class,
                () -> GuiLayout.thumbHeight(0, 200, 100));
    }

    private static Set<String> difference(Set<String> a, Set<String> b) {
        Set<String> out = new HashSet<>(a);
        out.removeAll(b);
        return out;
    }
}
