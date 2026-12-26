package com.arzh.vexor.feature.xp;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Pure XP-orb merge planning. Total XP is preserved exactly: a group is only
 * formed when its summed value fits under the cap, and nothing is ever
 * truncated or rounded.
 */
public final class XpMergeLogic {
    public record Orb(int index, double x, double y, double z, int value) {}
    public record Group(List<Integer> memberIndexes, int totalValue,
                        double x, double y, double z) {}

    private XpMergeLogic() {}

    /**
     * Total XP carried by one orb entity: {@code value * count}. Returns
     * -1 for any invalid orb (value &lt;= 0, count &lt;= 0, or a product
     * that overflows int / exceeds {@code capValue}); such orbs are left
     * exactly as vanilla made them, never "repaired" by clamping count to
     * 1 (that would invent or destroy XP).
     */
    public static int totalValue(int value, int count, int capValue) {
        if (value <= 0 || count <= 0 || capValue <= 0) return -1;
        long total = (long) value * (long) count;
        if (total > capValue || total > Integer.MAX_VALUE) return -1;
        return (int) total;
    }

    /**
     * Cursor over a live entity iterable with a TRUE per-pass iteration
     * bound: one {@link #scanWindow} call calls {@code next()} at most
     * {@code budget} times in total, including the wrap back to the head
     * when the tail is reached. There is no skip loop, so a huge entity
     * list cannot make one pass iterate more than the budget (the old
     * offset design iterated every skipped entity uncounted). The cursor
     * persists between passes, so entities past the budget are reached on
     * later passes instead of starving behind the same first entities.
     *
     * <p>The underlying iterable may change between passes; if its
     * iterator throws (concurrent modification in a modded environment)
     * the cursor resets and the window returns what it already matched.
     */
    public static final class ScanCursor<T> {
        private Iterator<T> iterator;

        /** One bounded window: matched items + total entities iterated. */
        public record Window<R>(List<R> matched, int iterated) {}

        /**
         * Iterate at most {@code budget} entities (and stop once
         * {@code maxMatched} items matched), mapping each through
         * {@code mapper}; present results are collected. Wraps to a fresh
         * iterator at most once per window, still inside the budget.
         */
        public <R> Window<R> scanWindow(Supplier<Iterator<T>> freshIterator,
                                        int budget, int maxMatched,
                                        Function<T, Optional<R>> mapper) {
            List<R> matched = new ArrayList<>();
            if (freshIterator == null || mapper == null || budget <= 0 || maxMatched <= 0) {
                return new Window<>(matched, 0);
            }
            int iterated = 0;
            boolean wrapped = false;
            try {
                if (iterator == null) iterator = freshIterator.get();
                while (iterated < budget && matched.size() < maxMatched) {
                    if (iterator == null || !iterator.hasNext()) {
                        if (wrapped) { iterator = null; break; }
                        wrapped = true;
                        iterator = freshIterator.get();
                        if (iterator == null || !iterator.hasNext()) {
                            iterator = null;
                            break;
                        }
                        continue;
                    }
                    T item = iterator.next();
                    iterated++;
                    if (item != null) mapper.apply(item).ifPresent(matched::add);
                }
            } catch (RuntimeException e) {
                iterator = null; // stale iterator: next pass starts fresh
            }
            return new Window<>(matched, iterated);
        }

        /** Forget the cursor (level unload / error recovery). */
        public void reset() {
            iterator = null;
        }
    }

    public static List<Group> plan(List<Orb> orbs, double radius, int capValue, int maxGroups) {
        List<Group> groups = new ArrayList<>();
        if (orbs == null || !Double.isFinite(radius) || radius <= 0 || capValue <= 0 || maxGroups <= 0) return groups;
        boolean[] used = new boolean[orbs.size()];
        double radiusSq = radius * radius;
        for (int i = 0; i < orbs.size() && groups.size() < maxGroups; i++) {
            if (used[i]) continue;
            Orb seed = orbs.get(i);
            if (seed.value() <= 0 || seed.value() >= capValue || !finite(seed)) continue;
            List<Integer> members = new ArrayList<>();
            List<Integer> positions = new ArrayList<>();
            members.add(seed.index());
            positions.add(i);
            int total = seed.value();
            double wx = seed.x() * seed.value(), wy = seed.y() * seed.value(), wz = seed.z() * seed.value();
            for (int j = i + 1; j < orbs.size(); j++) {
                if (used[j]) continue;
                Orb o = orbs.get(j);
                if (o.value() <= 0 || !finite(o) || (long) total + o.value() > capValue) continue;
                double dx = o.x() - seed.x(), dy = o.y() - seed.y(), dz = o.z() - seed.z();
                if (dx * dx + dy * dy + dz * dz > radiusSq) continue;
                members.add(o.index());
                positions.add(j);
                total += o.value();
                wx += o.x() * o.value(); wy += o.y() * o.value(); wz += o.z() * o.value();
            }
            if (members.size() < 2) continue;
            for (int m : positions) used[m] = true;
            groups.add(new Group(List.copyOf(members), total, wx / total, wy / total, wz / total));
        }
        return groups;
    }

    private static boolean finite(Orb o) {
        return Double.isFinite(o.x()) && Double.isFinite(o.y()) && Double.isFinite(o.z());
    }
}
