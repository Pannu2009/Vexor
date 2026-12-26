package com.arzh.vexor.client.render.host.portal;

import com.arzh.vexor.client.render.sight.PortalMask;

import java.util.Arrays;

/**
 * Plain main-method tests (no JUnit), exercising the pure opacity variant
 * so they do not depend on snapshot construction. Run (with the snapshot
 * package present):
 *   javac -d out $(find src/main/java src/test/java -name '*.java')
 *   java -cp out com.arzh.vexor.client.render.host.portal.PortalProducerTest
 * Exits non-zero on first failure.
 */
public final class PortalProducerTest {

    private static int checks = 0;

    private static void check(boolean cond, String label) {
        checks++;
        if (!cond) {
            System.err.println("FAIL: " + label);
            System.exit(1);
        }
        System.out.println("ok: " + label);
    }

    private static void checkSymmetric(long mask, String label) {
        boolean symmetric = true;
        for (int a = 0; a < PortalMask.FACES; a++) {
            for (int b = 0; b < PortalMask.FACES; b++) {
                symmetric &= PortalMask.canPass(mask, a, b) == PortalMask.canPass(mask, b, a);
            }
        }
        check(symmetric, label + ": mask is symmetric");
    }

    /** Occluding wall filling the x=8 plane, optionally with one hole. */
    private static boolean[] wallX8(boolean hole) {
        boolean[] occ = new boolean[PortalProducer.CELLS];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                occ[PortalProducer.index(8, y, z)] = true;
            }
        }
        if (hole) {
            occ[PortalProducer.index(8, 8, 8)] = false;
        }
        return occ;
    }

    public static void main(String[] args) {
        // --- Index layout ---
        check(PortalProducer.index(0, 0, 0) == 0
                        && PortalProducer.index(1, 0, 0) == 1
                        && PortalProducer.index(0, 0, 1) == 16
                        && PortalProducer.index(0, 1, 0) == 256
                        && PortalProducer.index(15, 15, 15) == 4095,
                "index layout y*256+z*16+x");

        // --- Empty / solid extremes, produced by the flood itself ---
        long empty = PortalProducer.computeMaskFromOpacity(new boolean[PortalProducer.CELLS]);
        check(empty == PortalMask.OPEN, "empty section is exactly OPEN");
        boolean[] solid = new boolean[PortalProducer.CELLS];
        Arrays.fill(solid, true);
        long sealed = PortalProducer.computeMaskFromOpacity(solid);
        check(sealed == PortalMask.SEALED, "fully solid section is exactly SEALED");

        // --- Wall x=8, no hole: separates -X from +X only ---
        long wall = PortalProducer.computeMaskFromOpacity(wallX8(false));
        check(!PortalMask.canPass(wall, PortalMask.NEG_X, PortalMask.POS_X),
                "wall no hole: -X cannot reach +X");
        check(!PortalMask.canPass(wall, PortalMask.POS_X, PortalMask.NEG_X),
                "wall no hole: +X cannot reach -X");
        check(PortalMask.reachableExits(wall, PortalMask.NEG_X)
                        == (0x3F & ~(1 << PortalMask.POS_X)),
                "wall no hole: -X reaches -X,-Y,+Y,-Z,+Z");
        check(PortalMask.reachableExits(wall, PortalMask.POS_X)
                        == (0x3F & ~(1 << PortalMask.NEG_X)),
                "wall no hole: +X reaches +X,-Y,+Y,-Z,+Z");
        // Side faces seed cells on both sides of the wall, so their rows
        // aggregate both regions and reach every exit (over-approximation).
        check(PortalMask.reachableExits(wall, PortalMask.NEG_Y) == 0x3F,
                "wall no hole: -Y row aggregates both sides, reaches all");
        checkSymmetric(wall, "wall no hole");

        // --- Wall x=8 with a single hole: connects through ---
        long holed = PortalProducer.computeMaskFromOpacity(wallX8(true));
        check(PortalMask.canPass(holed, PortalMask.NEG_X, PortalMask.POS_X),
                "wall with 1 hole: -X reaches +X");
        check(holed == PortalMask.OPEN, "wall with 1 hole: whole section connected, OPEN");
        checkSymmetric(holed, "wall with hole");

        // --- Checkerboard: passable cells are 6-isolated ---
        // Occluding where x+y+z is even; every face-adjacent neighbour of a
        // passable cell is occluding, so a flood never leaves its seed cell.
        // Each entry therefore reaches every face except its opposite
        // (seed cells sit on the entry plane and, across the plane, on each
        // side face, but none reaches the far plane).
        boolean[] checker = new boolean[PortalProducer.CELLS];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    checker[PortalProducer.index(x, y, z)] = ((x + y + z) & 1) == 0;
                }
            }
        }
        long checkerMask = PortalProducer.computeMaskFromOpacity(checker);
        for (int entry = 0; entry < PortalMask.FACES; entry++) {
            int expected = 0x3F & ~(1 << PortalMask.opposite(entry));
            check(PortalMask.reachableExits(checkerMask, entry) == expected,
                    "checkerboard: entry " + entry + " reaches all but opposite");
            check(PortalMask.canPass(checkerMask, entry, entry),
                    "checkerboard: entry " + entry + " reaches itself");
        }
        checkSymmetric(checkerMask, "checkerboard");

        // --- Single passable corner cell, rest solid ---
        boolean[] corner = new boolean[PortalProducer.CELLS];
        Arrays.fill(corner, true);
        corner[PortalProducer.index(0, 0, 0)] = false;
        long cornerMask = PortalProducer.computeMaskFromOpacity(corner);
        int cornerExits = (1 << PortalMask.NEG_X) | (1 << PortalMask.NEG_Y) | (1 << PortalMask.NEG_Z);
        check(PortalMask.reachableExits(cornerMask, PortalMask.NEG_X) == cornerExits,
                "corner cell: -X reaches exactly -X,-Y,-Z");
        check(PortalMask.reachableExits(cornerMask, PortalMask.POS_X) == 0,
                "corner cell: sealed +X face has no exits");
        checkSymmetric(cornerMask, "corner cell");

        // --- Fail-open inputs ---
        check(PortalProducer.computeMaskFromOpacity(null) == PortalMask.OPEN,
                "null opacity array fails open");
        check(PortalProducer.computeMaskFromOpacity(new boolean[10]) == PortalMask.OPEN,
                "wrong-length opacity array fails open");
        check(PortalProducer.computeMask(null) == PortalMask.OPEN,
                "null snapshot fails open");

        System.out.println("ALL " + checks + " CHECKS PASSED");
    }
}
