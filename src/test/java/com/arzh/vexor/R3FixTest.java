/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. */
package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;

import com.arzh.vexor.feature.xp.XpMergeLogic;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * R3-01 (P0 XP duplication) and R3-02 (config save) regressions.
 * Runtime NOT_RUN; pure-logic + source tripwires only.
 */
class R3FixTest {

    private XpMergeLogic.ScanCursor.Window<Integer> scanAll(
            XpMergeLogic.ScanCursor<Integer> cursor, List<Integer> entities,
            int budget) {
        return cursor.scanWindow(entities::iterator, budget, 512,
                e -> e >= 100 ? Optional.of(e) : Optional.empty());
    }

    @Test void smallerThanBudgetListMatchesEachOrbOnce() {
        // R3-01 repro: 50 entities, orbs at 100/101, budget 8192.
        // Old wrap matched [100, 101, 100, 101] and doubled XP.
        List<Integer> entities = new java.util.ArrayList<>();
        for (int i = 0; i < 50; i++) entities.add(i);
        entities.set(10, 100);
        entities.set(11, 101);
        var window = scanAll(new XpMergeLogic.ScanCursor<>(), entities, 8192);
        assertEquals(List.of(100, 101), window.matched());
        assertEquals(50, window.iterated());
    }

    @Test void loneOrbNeverGroupsWithItself() {
        List<XpMergeLogic.Group> groups = XpMergeLogic.plan(
                List.of(new XpMergeLogic.Orb(0, 0, 64, 0, 50)), 2.0, 1000, 64);
        assertTrue(groups.isEmpty());
    }

    @Test void matchedUniquenessAcrossCursorPasses() {
        List<Integer> entities = List.of(100, 1, 2, 101, 3, 102);
        XpMergeLogic.ScanCursor<Integer> cursor = new XpMergeLogic.ScanCursor<>();
        var first = scanAll(cursor, entities, 3);
        var second = scanAll(cursor, entities, 8192);
        assertEquals(List.of(100), first.matched());
        // Second pass continues from cursor, ends at exhaustion, no wrap
        // back to 100 within the same window.
        assertEquals(List.of(101, 102), second.matched());
        var third = scanAll(cursor, entities, 8192);
        assertEquals(List.of(100, 101, 102), third.matched());
    }

    @Test void exactTotalConservation() {
        List<XpMergeLogic.Orb> orbs = List.of(
                new XpMergeLogic.Orb(0, 0, 64, 0, 37),
                new XpMergeLogic.Orb(1, 0.5, 64, 0, 41),
                new XpMergeLogic.Orb(2, 1.0, 64, 0, 22));
        List<XpMergeLogic.Group> groups = XpMergeLogic.plan(orbs, 2.0, 1000, 64);
        assertEquals(1, groups.size());
        assertEquals(100, groups.get(0).totalValue());
        assertEquals(3, groups.get(0).memberIndexes().size());
        assertEquals(3, java.util.Set.copyOf(groups.get(0).memberIndexes()).size());
    }

    @Test void configWriteSavesToDisk() throws Exception {
        // R3-02 tripwire: persist must call spec.save(), not set() alone.
        String config = Files.readString(Path.of(
                "src/main/java/com/arzh/vexor/config/VexorConfig.java"));
        assertTrue(config.contains("spec.save()"), "R3-02 disk save");
        String merger = Files.readString(Path.of(
                "src/main/java/com/arzh/vexor/feature/xp/XpOrbMerger.java"));
        assertTrue(merger.contains("IdentityHashMap"), "R3-01 identity dedupe");
        assertTrue(merger.contains("onLevelUnload"), "R3-04 cursor cleanup");
    }

    @Test void noUnqualifiedCleanRoomWording() throws Exception {
        String screen = Files.readString(Path.of(
                "src/main/java/com/arzh/vexor/feature/ui/VexorSettingsScreen.java"));
        assertFalse(screen.contains("own clean-room layout"));
        String status = Files.readString(Path.of("IMPLEMENTATION-STATUS.md"));
        assertFalse(status.contains("own clean-room code"));
    }
}
