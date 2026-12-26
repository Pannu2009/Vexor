package com.arzh.vexor.client.render.host.portal;

import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.sight.PortalMask;

import java.util.function.BooleanSupplier;

/**
 * Computes a section's {@link PortalMask} from its cells: which entry faces
 * sight can enter through and leave by which exit faces.
 *
 * <p>Method (written for this codebase): a plain breadth-first flood fill
 * over the 16x16x16 cell grid, run once per entry face. The flood is seeded
 * with every passable cell on that face's plane (e.g. x=0 for -X) and spreads
 * to face-adjacent (6-connected) passable neighbours only — diagonal
 * corner/edge contact does not connect. Every section face the flood touches
 * becomes a reachable exit for that entry, including the entry face itself
 * whenever it has at least one passable cell. No other connectivity
 * structure is built; the 36-bit mask is the whole result.
 *
 * <p>A cell occludes only when it is {@link CellKind#FULL_OPAQUE} <em>and</em>
 * a full cube. Air, cutout, translucent, fluid, and non-full-cube opaque
 * cells are all passable, so the mask over-approximates sight: it may say
 * "passable" where a real ray would be blocked by a partial shape, but it
 * never seals a path that this cell model leaves open. For culling that is
 * the safe direction — extra sections drawn, none wrongly culled.
 *
 * <p>Note the mask aggregates per entry face, not per cell: if the -Y face
 * has passable cells on both sides of an interior wall, the -Y row reaches
 * exits on both sides even though no single entry cell reaches both. That
 * is inherent to the 36-bit encoding and likewise only over-approximates.
 *
 * <p>Complexity: six floods, each visiting at most 4096 cells with six
 * neighbour checks — under ~150k elementary operations worst case, and a
 * flood stops early once all six exits are known. Scratch is three flat
 * arrays (opacity, queue, visited stamps; ~36 KB) allocated per call, so
 * concurrent bake workers need no locking and share no mutable state. The
 * visited-stamp array avoids clearing a boolean grid between floods.
 *
 * <p>Fail-open: null input, a wrongly sized opacity array, any exception
 * from the snapshot, or cancellation (the supplied predicate, or the
 * calling thread's interrupt flag, which is left set) all yield
 * {@link PortalMask#OPEN} — unknown geometry is drawn, never culled.
 */
public final class PortalProducer {

    /** Section edge length in cells. */
    public static final int SIZE = 16;
    /** Cells per section: 16^3. */
    public static final int CELLS = SIZE * SIZE * SIZE;

    private PortalProducer() {}

    /**
     * Flat index of a cell in the opacity array: {@code y*256 + z*16 + x}.
     * Coordinates are section-local, 0..15 on each axis.
     */
    public static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    /**
     * Mask for one section snapshot. Only the interior 0..15 cube is read;
     * the snapshot's border cells (-1 / 16) are not needed because entry is
     * seeded on the section's own face planes. A null cell is passable.
     * Fail-open to {@link PortalMask#OPEN} on null input, snapshot
     * exceptions, or thread interruption.
     */
    public static long computeMask(SectionData data) {
        return computeMask(data, null);
    }

    /**
     * As {@link #computeMask(SectionData)}, additionally polling
     * {@code cancelled} (may be null) between snapshot rows and floods;
     * the snapshot's own {@link SectionData#cancelled()} signal is always
     * polled too. A cancelled bake gets {@link PortalMask#OPEN} instead of
     * a partial mask, so a stale result can never seal a section by
     * accident.
     */
    public static long computeMask(SectionData data, BooleanSupplier cancelled) {
        if (data == null) {
            return PortalMask.OPEN;
        }
        BooleanSupplier effective = () -> data.cancelled()
                || (cancelled != null && cancelled.getAsBoolean());
        try {
            boolean[] occluding = new boolean[CELLS];
            for (int y = 0; y < SIZE; y++) {
                if (isCancelled(effective)) {
                    return PortalMask.OPEN;
                }
                for (int z = 0; z < SIZE; z++) {
                    for (int x = 0; x < SIZE; x++) {
                        CellView cell = data.cell(x, y, z);
                        occluding[index(x, y, z)] = cell != null
                                && cell.kind() == CellKind.FULL_OPAQUE
                                && cell.fullCube();
                    }
                }
            }
            return flood(occluding, effective);
        } catch (RuntimeException e) {
            return PortalMask.OPEN;
        }
    }

    /**
     * Pure variant over a precomputed opacity grid, for callers (and tests)
     * that already have one. {@code occluding4096} uses {@link #index}
     * layout; true means the cell blocks sight. Null or wrong length fails
     * open to {@link PortalMask#OPEN}. The array is read, never modified.
     */
    public static long computeMaskFromOpacity(boolean[] occluding4096) {
        if (occluding4096 == null || occluding4096.length != CELLS) {
            return PortalMask.OPEN;
        }
        try {
            return flood(occluding4096, null);
        } catch (RuntimeException e) {
            return PortalMask.OPEN;
        }
    }

    private static boolean isCancelled(BooleanSupplier cancelled) {
        return Thread.currentThread().isInterrupted()
                || (cancelled != null && cancelled.getAsBoolean());
    }

    /** Six seeded floods, one per entry face; see class doc. */
    private static long flood(boolean[] occluding, BooleanSupplier cancelled) {
        long mask = PortalMask.SEALED;
        int[] queue = new int[CELLS];
        int[] seenStamp = new int[CELLS];
        int stamp = 0;

        for (int entry = 0; entry < PortalMask.FACES; entry++) {
            if (isCancelled(cancelled)) {
                return PortalMask.OPEN;
            }
            stamp++;
            int head = 0;
            int tail = 0;

            // Seed: every passable cell on the entry face's plane.
            for (int a = 0; a < SIZE; a++) {
                for (int b = 0; b < SIZE; b++) {
                    int idx = switch (entry) {
                        case PortalMask.NEG_X -> index(0, a, b);
                        case PortalMask.POS_X -> index(SIZE - 1, a, b);
                        case PortalMask.NEG_Y -> index(a, 0, b);
                        case PortalMask.POS_Y -> index(a, SIZE - 1, b);
                        case PortalMask.NEG_Z -> index(a, b, 0);
                        default -> index(a, b, SIZE - 1); // POS_Z
                    };
                    if (!occluding[idx] && seenStamp[idx] != stamp) {
                        seenStamp[idx] = stamp;
                        queue[tail++] = idx;
                    }
                }
            }

            int exits = 0;
            while (head < tail) {
                int idx = queue[head++];
                int x = idx & 15;
                int z = (idx >> 4) & 15;
                int y = idx >> 8;
                if (x == 0) exits |= 1 << PortalMask.NEG_X;
                if (x == SIZE - 1) exits |= 1 << PortalMask.POS_X;
                if (y == 0) exits |= 1 << PortalMask.NEG_Y;
                if (y == SIZE - 1) exits |= 1 << PortalMask.POS_Y;
                if (z == 0) exits |= 1 << PortalMask.NEG_Z;
                if (z == SIZE - 1) exits |= 1 << PortalMask.POS_Z;
                if (exits == 0x3F) {
                    break; // every exit reached; nothing more to learn
                }
                if (x > 0) tail = offer(occluding, seenStamp, stamp, queue, tail, idx - 1);
                if (x < SIZE - 1) tail = offer(occluding, seenStamp, stamp, queue, tail, idx + 1);
                if (z > 0) tail = offer(occluding, seenStamp, stamp, queue, tail, idx - SIZE);
                if (z < SIZE - 1) tail = offer(occluding, seenStamp, stamp, queue, tail, idx + SIZE);
                if (y > 0) tail = offer(occluding, seenStamp, stamp, queue, tail, idx - SIZE * SIZE);
                if (y < SIZE - 1) tail = offer(occluding, seenStamp, stamp, queue, tail, idx + SIZE * SIZE);
            }

            for (int exit = 0; exit < PortalMask.FACES; exit++) {
                if ((exits & (1 << exit)) != 0) {
                    mask = PortalMask.withPassage(mask, entry, exit);
                }
            }
        }
        return mask;
    }

    private static int offer(boolean[] occluding, int[] seenStamp, int stamp,
                             int[] queue, int tail, int idx) {
        if (!occluding[idx] && seenStamp[idx] != stamp) {
            seenStamp[idx] = stamp;
            queue[tail++] = idx;
        }
        return tail;
    }
}
