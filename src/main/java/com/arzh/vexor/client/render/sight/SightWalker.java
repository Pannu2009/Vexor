package com.arzh.vexor.client.render.sight;

import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * Breadth-first sight walk over sections: starting at the camera section,
 * step through faces that the current section's {@link PortalMask} says are
 * passable, culling neighbours outside the frustum or beyond the radius.
 *
 * <p>State is (section, entryFace): reaching the same section through a
 * different face can open different exits, so visited-tracking includes the
 * entry face, while the result list contains each section once. The queue
 * is a pair of growable primitive arrays (packed address key + entry face)
 * used as a ring buffer — no recursion, no per-step allocation.
 *
 * <p>Fail-open: sections with no portal data are treated as
 * {@link PortalMask#OPEN}; budget exhaustion stops the walk and sets
 * {@code truncated} instead of guessing.
 */
public final class SightWalker {

    /** Supplies portal connectivity; return PortalMask.OPEN if unknown. */
    @FunctionalInterface
    public interface PortalLookup {
        long maskFor(SectionAddress section);
    }

    /** Outcome of one walk. Sections are in BFS (near-to-far) order. */
    public record WalkResult(List<SectionAddress> sections, boolean truncated, int statesVisited) {}

    private SightWalker() {}

    public static WalkResult walk(SectionAddress start, FrustumPlanes frustum,
                                  PortalLookup portals, int radiusSections,
                                  SightBudget budget) {
        if (start == null || frustum == null || portals == null || budget == null) {
            throw new IllegalArgumentException("walk arguments must not be null");
        }
        if (radiusSections < 0) {
            throw new IllegalArgumentException("radius must be >= 0");
        }

        List<SectionAddress> result = new ArrayList<>();
        HashSet<Long> seenSections = new HashSet<>();
        HashSet<Long> seenStates = new HashSet<>();
        // Exits already traversed per section. Re-entering a section only
        // needs to traverse exits not yet explored, which collapses the
        // open-space case to one effective visit per section.
        HashMap<Long, Integer> exploredExits = new HashMap<>();

        // Ring-buffer queue; capacity doubles when full. Entry face -1 is
        // stored as 6 so it fits the same small-int slot.
        long[] queueKeys = new long[256];
        byte[] queueEntry = new byte[256];
        int head = 0, tail = 0, queued = 0, totalPushes = 0;
        boolean truncated = false;
        int statesVisited = 0;
        int radiusSq = radiusSections * radiusSections;

        queueKeys[tail] = start.packedKey();
        queueEntry[tail] = 6; // start: sight may leave through any face
        tail = (tail + 1) % queueKeys.length;
        queued++;
        totalPushes++;
        seenStates.add(stateKey(start.packedKey(), 6));

        while (head != tail || queued == queueKeys.length) {
            long key = queueKeys[head];
            int entry = queueEntry[head];
            head = (head + 1) % queueKeys.length;
            queued--;

            SectionAddress here = SectionAddress.fromPackedKey(key);
            if (seenSections.add(key)) {
                result.add(here);
            }

            long mask = portals.maskFor(here);
            int exits = entry == 6 ? 0x3F : PortalMask.reachableExits(mask, entry);
            int already = exploredExits.getOrDefault(key, 0);
            exits &= ~already;
            if (exits == 0) continue;
            // Budget counts effective visits (states that open new exits),
            // not pruned re-entries.
            if (statesVisited >= budget.maxVisited()) {
                truncated = true;
                break;
            }
            statesVisited++;
            exploredExits.put(key, already | exits);
            for (int face = 0; face < PortalMask.FACES; face++) {
                if ((exits & (1 << face)) == 0) continue;
                SectionAddress next = here.neighbour(face);
                if (next.distanceSquaredTo(start) > radiusSq) continue;
                if (!frustum.sectionVisible(next)) continue;
                int nextEntry = PortalMask.opposite(face);
                long nextKey = next.packedKey();
                if (!seenStates.add(stateKey(nextKey, nextEntry))) continue;
                if (totalPushes >= budget.maxQueued()) {
                    truncated = true;
                    continue;
                }
                if (queued == queueKeys.length) {
                    long[] biggerKeys = new long[queueKeys.length * 2];
                    byte[] biggerEntry = new byte[queueEntry.length * 2];
                    for (int i = 0; i < queued; i++) {
                        biggerKeys[i] = queueKeys[(head + i) % queueKeys.length];
                        biggerEntry[i] = queueEntry[(head + i) % queueEntry.length];
                    }
                    queueKeys = biggerKeys;
                    queueEntry = biggerEntry;
                    head = 0;
                    tail = queued;
                }
                queueKeys[tail] = nextKey;
                queueEntry[tail] = (byte) nextEntry;
                tail = (tail + 1) % queueKeys.length;
                queued++;
                totalPushes++;
            }
            if (queued == 0) break;
        }

        return new WalkResult(List.copyOf(result), truncated, statesVisited);
    }

    /** Packed key uses 54 bits; entry face (0..6) fits in the top bits. */
    private static long stateKey(long packedKey, int entry) {
        return packedKey | ((long) entry << 56);
    }
}
