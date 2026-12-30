package com.arzh.vexor.chronicx.visibility;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Breadth-first visibility walk over a grid of sections.
 *
 * <p>The walk starts in the camera's section and spreads to neighbours only
 * through passages the current section's {@link SectionConnectivity} allows
 * for the face the walk entered through. A section hidden behind solid
 * geometry is therefore never reached, which is the whole point: in a cave
 * system or inside a building, most of the loaded world is occluded this way
 * even though it sits inside the view frustum.
 *
 * <p>Key details, all standard graph-traversal practice:
 * <ul>
 *   <li><b>Visited state is per entry face, not per section.</b> Entering a
 *       section from the west may unlock different exits than entering it
 *       from the south, so a section can be expanded up to six times (once
 *       per entry face) while appearing once in the visible list. A plain
 *       per-section visited flag would wrongly prune the second arrival.</li>
 *   <li><b>Absent sections are walls.</b> A position with no connectivity
 *       recorded (unloaded, or never built) is not entered. A section
 *       recorded as {@link SectionConnectivity#FULLY_BLOCKED} is likewise
 *       not entered, except as the start section: the camera can be inside
 *       a section whose own mask says solid (noclip, spectator, a block
 *       placed around the camera), and the walk must still escape it.</li>
 *   <li><b>Dead ends render.</b> A section is added to the visible list when
 *       first reached, whether or not it leads anywhere further.</li>
 *   <li><b>BFS order is roughly near-to-far</b> in section steps, which is a
 *       reasonable default draw order for opaque geometry.</li>
 * </ul>
 *
 * <p>Optional limits: a Chebyshev radius around the start section, and
 * frustum culling of each candidate section's AABB. Frustum culling here is
 * aggressive: a section fully outside the frustum is neither listed nor
 * expanded, so a visible section reachable <i>only</i> by passing through an
 * off-screen section would be missed. In practice sight lines travel
 * roughly straight, so this is the usual trade-off; leave the frustum unset
 * if exactness matters more than the saved expansions, and frustum-test the
 * resulting list at draw time instead.
 */
public final class SectionGraph {

    /** Traversal limits; {@code null} frustum / negative radius mean "none". */
    public record Options(Frustum frustum, double sectionSize, int maxChebyshevRadius) {

        public Options {
            if (frustum != null && !(sectionSize > 0.0)) {
                throw new IllegalArgumentException(
                        "sectionSize must be > 0 when a frustum is set: " + sectionSize);
            }
        }

        public static Options none() {
            return new Options(null, 16.0, -1);
        }

        public static Options radius(int maxChebyshevRadius) {
            return new Options(null, 16.0, maxChebyshevRadius);
        }

        public static Options frustum(Frustum frustum, double sectionSize) {
            return new Options(Objects.requireNonNull(frustum, "frustum"), sectionSize, -1);
        }
    }

    /**
     * @param visible       sections reached, in BFS (near-to-far) order,
     *                      start section first, each at most once
     * @param expansions    queue pops processed, including re-expansions of a
     *                      section entered through a new face; a cost meter
     */
    public record Result(List<SectionPos> visible, int expansions) {
    }

    private record QueueEntry(SectionPos pos, int entryFaceOrdinal) {
    }

    private final Map<SectionPos, SectionConnectivity> sections = new HashMap<>();

    public void put(SectionPos pos, SectionConnectivity connectivity) {
        sections.put(Objects.requireNonNull(pos, "pos"),
                Objects.requireNonNull(connectivity, "connectivity"));
    }

    public void remove(SectionPos pos) {
        sections.remove(pos);
    }

    public SectionConnectivity get(SectionPos pos) {
        return sections.get(pos);
    }

    public int size() {
        return sections.size();
    }

    public Result traverse(SectionPos start) {
        return traverse(start, Options.none());
    }

    public Result traverse(SectionPos start, Options options) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(options, "options");

        List<SectionPos> visible = new ArrayList<>();
        // Per-section bitmask of entry faces already expanded (bit 6 = start).
        Map<SectionPos, Integer> expandedFrom = new HashMap<>();
        ArrayDeque<QueueEntry> queue = new ArrayDeque<>();

        visible.add(start);
        expandedFrom.put(start, 1 << 6);
        queue.addLast(new QueueEntry(start, -1));

        int expansions = 0;
        while (!queue.isEmpty()) {
            QueueEntry current = queue.removeFirst();
            expansions++;
            SectionPos pos = current.pos();
            SectionConnectivity connectivity = sections.get(pos);
            boolean isStart = current.entryFaceOrdinal() < 0;
            Direction entryFace = isStart ? null : Direction.values()[current.entryFaceOrdinal()];

            for (Direction exit : Direction.values()) {
                boolean passage;
                if (connectivity == null) {
                    // Unknown section: only the start may be escaped blindly,
                    // in every direction, since nothing is known about it.
                    passage = isStart;
                } else if (isStart) {
                    passage = connectivity.isFullyBlocked()
                            || connectivity.allowsExitFromInside(exit);
                } else {
                    passage = connectivity.allows(entryFace, exit);
                }
                if (!passage) {
                    continue;
                }

                SectionPos neighbour = pos.offset(exit);
                if (options.maxChebyshevRadius() >= 0
                        && neighbour.chebyshevDistanceTo(start) > options.maxChebyshevRadius()) {
                    continue;
                }
                SectionConnectivity neighbourConnectivity = sections.get(neighbour);
                if (neighbourConnectivity == null || neighbourConnectivity.isFullyBlocked()) {
                    continue;
                }
                if (options.frustum() != null
                        && !options.frustum().isVisible(
                                Aabb.ofSection(neighbour, options.sectionSize()))) {
                    continue;
                }

                Direction neighbourEntry = exit.opposite();
                int seenMask = expandedFrom.getOrDefault(neighbour, 0);
                if (seenMask == 0) {
                    visible.add(neighbour);
                }
                if ((seenMask & neighbourEntry.bit()) != 0) {
                    continue;
                }
                expandedFrom.put(neighbour, seenMask | neighbourEntry.bit());
                queue.addLast(new QueueEntry(neighbour, neighbourEntry.ordinal()));
            }
        }
        return new Result(List.copyOf(visible), expansions);
    }
}
