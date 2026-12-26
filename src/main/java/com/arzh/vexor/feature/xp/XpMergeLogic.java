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

    public static List<Group> plan(List<Orb> orbs, double radius, int capValue, int maxGroups) {
        List<Group> groups = new ArrayList<>();
        if (orbs == null || !Double.isFinite(radius) || radius <= 0 || capValue <= 0 || maxGroups <= 0) return groups;
        boolean[] used = new boolean[orbs.size()];
        double radiusSq = radius * radius;
        for (int i = 0; i < orbs.size() && groups.size() < maxGroups; i++) {
            if (used[i]) continue;
            Orb seed = orbs.get(i);
            if (seed.value() <= 0 || seed.value() >= capValue) continue;
            List<Integer> members = new ArrayList<>();
            List<Integer> positions = new ArrayList<>();
            members.add(seed.index());
            positions.add(i);
            int total = seed.value();
            double wx = seed.x() * seed.value(), wy = seed.y() * seed.value(), wz = seed.z() * seed.value();
            for (int j = i + 1; j < orbs.size(); j++) {
                if (used[j]) continue;
                Orb o = orbs.get(j);
                if (o.value() <= 0 || (long) total + o.value() > capValue) continue;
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
}
