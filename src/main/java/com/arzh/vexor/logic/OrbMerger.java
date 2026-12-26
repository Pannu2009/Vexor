package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Merges nearby experience orbs into fewer, larger orbs.
 * Invariant: total experience value is preserved exactly; overflow past
 * the per-orb cap remains as its own orb, never destroyed.
 * Spatial hash cell size equals the merge radius, so only the 27
 * neighbouring cells can contain merge candidates.
 */
public final class OrbMerger {
    /** Immutable orb snapshot. Age in ticks since spawn. */
    public record Orb(double x, double y, double z, int value, int ageTicks) {
        public Orb {
            if (value <= 0) throw new IllegalArgumentException("orb value must be positive");
            if (ageTicks < 0) throw new IllegalArgumentException("age must be >= 0");
        }
    }

    private final double radius;
    private final int valueCap;
    private final int minAgeTicks;
    private boolean enabled = true;
    private long merges, orbsIn, orbsOut;

    /**
     * Defaults derived in design note: radius 1.5 blocks (inside typical
     * pickup attraction range, so merged orbs still get collected),
     * cap 1024 value per orb (bounds single-orb loss on despawn),
     * min age 10 ticks (half a second for spawn scatter to settle).
     */
    public OrbMerger() { this(1.5, 1024, 10); }

    public OrbMerger(double radius, int valueCap, int minAgeTicks) {
        if (radius <= 0) throw new IllegalArgumentException("radius must be positive");
        if (valueCap < 1) throw new IllegalArgumentException("cap must be >= 1");
        if (minAgeTicks < 0) throw new IllegalArgumentException("min age must be >= 0");
        this.radius = radius; this.valueCap = valueCap; this.minAgeTicks = minAgeTicks;
    }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public List<Orb> merge(List<Orb> input) {
        orbsIn += input.size();
        if (!enabled || input.size() < 2) { orbsOut += input.size(); return List.copyOf(input); }
        double r2 = radius * radius;
        Map<Long, List<Orb>> grid = new HashMap<>();
        List<Orb> result = new ArrayList<>();
        for (Orb orb : input) {
            if (orb.ageTicks() < minAgeTicks) { result.add(orb); continue; }
            Orb host = findHost(grid, orb, r2);
            if (host == null) {
                result.add(orb);
                grid.computeIfAbsent(cellKey(orb), k -> new ArrayList<>()).add(orb);
            } else {
                int combined = host.value() + orb.value();
                int kept = Math.min(combined, valueCap);
                Orb merged = new Orb(host.x(), host.y(), host.z(), kept, Math.max(host.ageTicks(), orb.ageTicks()));
                replace(result, host, merged);
                replaceInGrid(grid, host, merged);
                merges++;
                int overflow = combined - kept;
                if (overflow > 0) result.add(new Orb(orb.x(), orb.y(), orb.z(), overflow, orb.ageTicks()));
            }
        }
        orbsOut += result.size();
        return result;
    }

    private Orb findHost(Map<Long, List<Orb>> grid, Orb orb, double r2) {
        long cx = cell(orb.x()), cy = cell(orb.y()), cz = cell(orb.z());
        for (long dx = -1; dx <= 1; dx++) for (long dy = -1; dy <= 1; dy++) for (long dz = -1; dz <= 1; dz++) {
            List<Orb> cellOrbs = grid.get(packCell(cx + dx, cy + dy, cz + dz));
            if (cellOrbs == null) continue;
            for (Orb candidate : cellOrbs) {
                if (candidate.value() >= valueCap) continue;
                double ddx = candidate.x() - orb.x(), ddy = candidate.y() - orb.y(), ddz = candidate.z() - orb.z();
                if (ddx * ddx + ddy * ddy + ddz * ddz <= r2) return candidate;
            }
        }
        return null;
    }

    private long cell(double coord) { return (long) Math.floor(coord / radius); }
    private long cellKey(Orb o) { return packCell(cell(o.x()), cell(o.y()), cell(o.z())); }
    // 21 bits per axis: cell coords within +-2^20 cells of origin, far past world border / radius.
    private static long packCell(long x, long y, long z) {
        long mask = (1L << 21) - 1;
        return ((x & mask) << 42) | ((y & mask) << 21) | (z & mask);
    }
    private static void replace(List<Orb> list, Orb oldOrb, Orb newOrb) {
        for (int i = 0; i < list.size(); i++) if (list.get(i) == oldOrb) { list.set(i, newOrb); return; }
    }
    private void replaceInGrid(Map<Long, List<Orb>> grid, Orb oldOrb, Orb newOrb) {
        List<Orb> cellOrbs = grid.get(cellKey(oldOrb));
        if (cellOrbs != null) replace(cellOrbs, oldOrb, newOrb);
    }

    public long merges() { return merges; }
    public long orbsIn() { return orbsIn; }
    public long orbsOut() { return orbsOut; }
}
