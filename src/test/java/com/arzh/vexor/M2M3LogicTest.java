package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;
import com.arzh.vexor.feature.culling.DistanceLogic;
import com.arzh.vexor.feature.culling.OcclusionLogic;
import com.arzh.vexor.feature.skips.SkipLogic;
import com.arzh.vexor.feature.xp.XpMergeLogic;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class M2M3LogicTest {
    private OcclusionLogic.BlockProbe wallAt(int wx) {
        return (x, y, z) -> x == wx ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE
                : OcclusionLogic.BlockKind.OPEN;
    }

    @Test void occlusionHidesOnlyWhenAllSamplesBlocked() {
        double[][] samples = OcclusionLogic.samplesFor(10.2, 64, 0.2, 10.8, 66, 0.8);
        assertTrue(OcclusionLogic.allSamplesBlocked(wallAt(5), 0.5, 65, 0.5, samples));
        // No wall: visible.
        assertFalse(OcclusionLogic.allSamplesBlocked(wallAt(99), 0.5, 65, 0.5, samples));
        // Wall only in front of some samples (gap at z): visible.
        OcclusionLogic.BlockProbe partial = (x, y, z) ->
                (x == 5 && z == 0) ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE
                        : OcclusionLogic.BlockKind.OPEN;
        double[][] wide = OcclusionLogic.samplesFor(10.2, 64, 0.2, 10.8, 66, 3.8);
        assertFalse(OcclusionLogic.allSamplesBlocked(partial, 0.5, 65, 0.5, wide));
    }

    @Test void occlusionFailsOpen() {
        double[][] samples = OcclusionLogic.samplesFor(10.2, 64, 0.2, 10.8, 66, 0.8);
        // Unknown blocks: render.
        assertFalse(OcclusionLogic.allSamplesBlocked(
                (x, y, z) -> OcclusionLogic.BlockKind.UNKNOWN, 0.5, 65, 0.5, samples));
        // Camera inside opaque block: render.
        assertFalse(OcclusionLogic.allSamplesBlocked(wallAt(0), 0.5, 65, 0.5, samples));
        // Entity in same voxel / degenerate input: render.
        assertFalse(OcclusionLogic.allSamplesBlocked(wallAt(5), 0.5, 65, 0.5,
                new double[][] {{0.6, 65, 0.5}}));
        assertFalse(OcclusionLogic.allSamplesBlocked(null, 0, 0, 0, samples));
        assertFalse(OcclusionLogic.allSamplesBlocked(wallAt(5), Double.NaN, 0, 0, samples));
        assertFalse(OcclusionLogic.allSamplesBlocked(wallAt(5), 0.5, 65, 0.5, new double[0][]));
    }

    @Test void distanceHysteresis() {
        assertFalse(DistanceLogic.hidden(false, 79 * 79, 80));
        assertTrue(DistanceLogic.hidden(false, 81 * 81, 80));
        // Once hidden, stays hidden until inside 92% of the limit.
        assertTrue(DistanceLogic.hidden(true, 75 * 75, 80));
        assertFalse(DistanceLogic.hidden(true, 73 * 73, 80));
        // Disabled / degenerate: never hide.
        assertFalse(DistanceLogic.hidden(false, 10000, 0));
        assertFalse(DistanceLogic.hidden(true, Double.NaN, 80));
    }

    @Test void facingAwayOnlyWhenStrictlyBehind() {
        // Painting at origin facing +z; camera behind at -z.
        assertTrue(DistanceLogic.facingAway(0, 0, -5, 0, 0, 0, 0, 0, 1));
        assertFalse(DistanceLogic.facingAway(0, 0, 5, 0, 0, 0, 0, 0, 1));
        assertFalse(DistanceLogic.facingAway(5, 0, 0, 0, 0, 0, 0, 0, 1)); // edge-on renders
    }

    @Test void xpMergePreservesTotalExactlyAndRespectsCap() {
        List<XpMergeLogic.Orb> orbs = List.of(
                new XpMergeLogic.Orb(0, 0, 0, 0, 100),
                new XpMergeLogic.Orb(1, 1, 0, 0, 250),
                new XpMergeLogic.Orb(2, 0, 1, 0, 7),
                new XpMergeLogic.Orb(3, 50, 0, 0, 100)); // too far
        List<XpMergeLogic.Group> groups = XpMergeLogic.plan(orbs, 2.0, 1000, 64);
        assertEquals(1, groups.size());
        assertEquals(357, groups.get(0).totalValue());
        assertEquals(Set.of(0, 1, 2), Set.copyOf(groups.get(0).memberIndexes()));

        // Cap: 600 + 600 would exceed 1000, so no group forms at all here
        // beyond what fits; total is never truncated.
        List<XpMergeLogic.Orb> big = List.of(
                new XpMergeLogic.Orb(0, 0, 0, 0, 600),
                new XpMergeLogic.Orb(1, 1, 0, 0, 600),
                new XpMergeLogic.Orb(2, 0, 1, 0, 300));
        List<XpMergeLogic.Group> capped = XpMergeLogic.plan(big, 2.0, 1000, 64);
        assertEquals(1, capped.size());
        assertEquals(900, capped.get(0).totalValue()); // 600 + 300, second 600 left alone

        assertTrue(XpMergeLogic.plan(orbs, 0, 1000, 64).isEmpty());
        assertTrue(XpMergeLogic.plan(List.of(), 2.0, 1000, 64).isEmpty());
    }

    @Test void skipPredicatesAreExact() {
        assertTrue(SkipLogic.fovEffectIsOff(0.0));
        assertFalse(SkipLogic.fovEffectIsOff(0.5));
        assertFalse(SkipLogic.fovEffectIsOff(Double.NaN));
        assertTrue(SkipLogic.particleIsEmpty(null));
        assertFalse(SkipLogic.particleIsEmpty(new Object()));
    }
}
