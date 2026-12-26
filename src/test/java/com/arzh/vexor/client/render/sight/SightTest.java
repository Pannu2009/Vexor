package com.arzh.vexor.client.render.sight;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.core.VexorSettings;

import java.util.Arrays;

/**
 * Plain main-method tests (no JUnit). Run:
 *   javac -d out $(find src/main/java/com/arzh/vexor/client/render/core \
 *       src/main/java/com/arzh/vexor/client/render/sight \
 *       src/test/java -name '*.java')
 *   java -cp out com.arzh.vexor.client.render.sight.SightTest
 * Exits non-zero on first failure.
 */
public final class SightTest {

    private static int checks = 0;

    private static void check(boolean cond, String label) {
        checks++;
        if (!cond) {
            System.err.println("FAIL: " + label);
            System.exit(1);
        }
        System.out.println("ok: " + label);
    }

    /** Perspective looking down -Z, 90-degree fov, near 1, far 200. */
    private static FrustumPlanes lookingDownNegativeZ() {
        float near = 1f, far = 200f;
        float[] m = new float[16];
        m[0] = 1f;                       // x scale (fov 90, aspect 1)
        m[5] = 1f;                       // y scale
        m[10] = (far + near) / (near - far);
        m[11] = -1f;
        m[14] = 2f * far * near / (near - far);
        return FrustumPlanes.fromViewProjection(m);
    }

    /** Huge orthographic-ish frustum: everything within +/-1000 blocks. */
    private static FrustumPlanes hugeFrustum() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = 0.001f;
        m[15] = 1f;
        return FrustumPlanes.fromViewProjection(m);
    }

    public static void main(String[] args) {
        // --- Frustum ---
        FrustumPlanes f = lookingDownNegativeZ();
        check(f.sectionVisible(new SectionAddress(0, 0, -5)),
                "frustum keeps section in front of camera");
        check(!f.sectionVisible(new SectionAddress(0, 0, 5)),
                "frustum culls section behind camera");
        check(!f.sectionVisible(new SectionAddress(20, 0, -5)),
                "frustum culls section far to the side");

        // --- Portal BFS ---
        SectionAddress start = new SectionAddress(0, 0, 0);
        // Corridor along +X: section x=1 only passes -X entry to +X exit.
        long corridor = PortalMask.withPassage(PortalMask.SEALED,
                PortalMask.NEG_X, PortalMask.POS_X);
        SightWalker.PortalLookup lookup = s -> s.sx() == 1 ? corridor : PortalMask.OPEN;
        SightWalker.WalkResult r = SightWalker.walk(start, hugeFrustum(), lookup,
                4, SightBudget.forRadius(4));
        check(r.sections().contains(new SectionAddress(3, 0, 0)),
                "BFS passes through corridor section along +X");
        check(!r.truncated(), "walk within budget is not truncated");

        // Sealed section at x=1 blocks everything beyond it on +X, but the
        // walk can still go around via other axes within radius... radius 2
        // around a sealed neighbour: (2,0,0) reachable via (1,1,0)->(2,1,0)
        // ->(2,0,0) only if those are open; they are, so instead seal a full
        // wall plane x=1 for all y,z in range and expect x>=2 unreachable.
        SightWalker.PortalLookup wall = s -> s.sx() == 1 ? PortalMask.SEALED : PortalMask.OPEN;
        SightWalker.WalkResult rw = SightWalker.walk(start, hugeFrustum(), wall,
                3, SightBudget.forRadius(3));
        check(rw.sections().stream().noneMatch(s -> s.sx() >= 2),
                "BFS respects sealed portal wall");
        check(rw.sections().contains(new SectionAddress(-2, 0, 0)),
                "BFS still reaches sections on the open side");

        // --- Budget ---
        SightWalker.WalkResult rb = SightWalker.walk(start, hugeFrustum(),
                s -> PortalMask.OPEN, 8, new SightBudget(3, 1000));
        check(rb.truncated(), "budget exhaustion reports truncated");
        check(rb.statesVisited() <= 3, "budget caps visited states");

        // --- Coordinate rule ---
        float[] local = {0, 0, 0, 16, 0, 0, 16, 16, 0, 0, 16, 0};
        LocalQuad quad = new LocalQuad(local, SurfaceKind.OPAQUE);
        SectionAddress farSection = new SectionAddress(100_000, 12, -100_000);
        check(farSection.originBlockX() == 1_600_000,
                "far section origin is large");
        check(Arrays.equals(quad.positionsCopy(), local),
                "quad at far section origin keeps exact local coordinates");
        boolean rejected = false;
        try {
            new LocalQuad(new float[]{1_600_000, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                    SurfaceKind.OPAQUE);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "world-space coordinate baked into quad is rejected");

        // --- Addressing ---
        SectionAddress a = new SectionAddress(-1_875_000, -4, 1_875_000);
        check(SectionAddress.fromPackedKey(a.packedKey()).equals(a),
                "packed key round-trips at world-border extremes");
        check(SectionAddress.ofBlock(-1, -1, -1).equals(new SectionAddress(-1, -1, -1)),
                "ofBlock floors negative coordinates");
        check(start.neighbour(PortalMask.POS_X).equals(new SectionAddress(1, 0, 0)),
                "neighbour step +X");

        // --- Portal mask encoding ---
        check(PortalMask.opposite(PortalMask.NEG_X) == PortalMask.POS_X
                        && PortalMask.opposite(PortalMask.POS_Z) == PortalMask.NEG_Z,
                "opposite face pairing");
        check(PortalMask.canPass(corridor, PortalMask.NEG_X, PortalMask.POS_X)
                        && !PortalMask.canPass(corridor, PortalMask.NEG_X, PortalMask.POS_Y),
                "corridor mask allows only its passage");

        // --- Settings presets ---
        VexorSettings settings = new VexorSettings();
        settings.applyPreset(VexorSettings.QualityPreset.FASTEST);
        check(settings.renderDistanceSections == 6 && !settings.smoothLighting, // reconciled FASTEST r=6 (lane 1)
                "Fastest preset values");
        settings.applyPreset(VexorSettings.QualityPreset.BEST_VIDEO);
        check(settings.renderDistanceSections == 20 && settings.smoothLighting,
                "Best Video preset values");
        settings.renderDistanceSections = 999;
        settings.sanitise();
        check(settings.renderDistanceSections == 32, "sanitise clamps render distance");

        System.out.println("ALL " + checks + " CHECKS PASSED");
    }
}
