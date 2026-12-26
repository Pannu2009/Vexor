package com.arzh.vexor.client.render.bake;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Neighbour invalidation for a block change. The containing section always
 * rebakes. A neighbouring section rebakes only when the changed block sits
 * on the shared border (local coordinate 0 or 15 on that axis), because
 * only border blocks alter faces the neighbour draws. A block on two or
 * three borders also pulls in the edge/corner sections, so one signal
 * expands to 1, 2, 4, or 8 sections — never the full 27. Submissions go
 * through the coalescing queue, so overlapping signals collapse into one
 * job per section.
 */
public final class NeighborSignal {

    private NeighborSignal() {
    }

    /** Sections affected by a change at the given block position. */
    public static List<SectionRef> affectedSections(int blockX, int blockY, int blockZ) {
        SectionRef home = SectionRef.containingBlock(blockX, blockY, blockZ);
        int[] xs = axisOffsets(Math.floorMod(blockX, 16));
        int[] ys = axisOffsets(Math.floorMod(blockY, 16));
        int[] zs = axisOffsets(Math.floorMod(blockZ, 16));
        List<SectionRef> result = new ArrayList<>(xs.length * ys.length * zs.length);
        for (int dx : xs) {
            for (int dy : ys) {
                for (int dz : zs) {
                    result.add(home.offset(dx, dy, dz));
                }
            }
        }
        return result;
    }

    private static int[] axisOffsets(int local) {
        if (local == 0) {
            return new int[]{0, -1};
        }
        if (local == 15) {
            return new int[]{0, 1};
        }
        return new int[]{0};
    }

    /**
     * Signal a block change to a crew: submit every affected section,
     * prioritised by squared distance to {@code cameraSection}. Returns the
     * tickets that were accepted or coalesced (rejected-full sections are
     * simply absent and stay on vanilla rendering).
     */
    public static List<BakeTicket> signal(BakeCrew crew, int blockX, int blockY, int blockZ,
                                          SectionRef cameraSection,
                                          Function<SectionRef, SectionSnapshot> snapshotFactory,
                                          Consumer<BakeOutcome> listener) {
        List<BakeTicket> tickets = new ArrayList<>();
        for (SectionRef section : affectedSections(blockX, blockY, blockZ)) {
            Optional<BakeTicket> ticket = crew.submit(section,
                    section.distanceSquaredTo(cameraSection),
                    () -> snapshotFactory.apply(section), listener);
            ticket.ifPresent(tickets::add);
        }
        return tickets;
    }
}
