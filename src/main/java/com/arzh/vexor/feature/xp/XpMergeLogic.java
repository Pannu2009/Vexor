package com.arzh.vexor.feature.xp;

import java.util.ArrayList;
import java.util.List;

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
     * Rotating scan window: where the next bounded entity scan should
     * start so orbs beyond the per-pass examined cap are reached on later
     * passes instead of starving behind the same first entities forever.
     * A completed full scan ({@code reachedEnd}) restarts at 0.
     */
    public static int nextScanOffset(int offset, int examined, boolean reachedEnd) {
        if (reachedEnd || examined <= 0) return 0;
        long next = (long) Math.max(0, offset) + examined;
        return next > Integer.MAX_VALUE ? 0 : (int) next;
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
