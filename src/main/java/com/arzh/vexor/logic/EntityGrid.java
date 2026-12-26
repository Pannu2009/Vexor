package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Uniform-grid spatial index over entity ids. Acceleration only: query
 * results are defined as exactly the brute-force set, enforced by an exact
 * filter after the cell scan. Cell edge is 16 blocks (one chunk section, a
 * standard Minecraft dimension) so a section's entities share a cell.
 * Single-threaded (server thread).
 */
public final class EntityGrid {
    public static final double CELL_EDGE = 16.0;

    private record Pos(double x, double y, double z) {}

    private final Map<Long, Set<Long>> cells = new HashMap<>();
    private final Map<Long, Pos> positions = new HashMap<>();
    private final LogicGate gate = new LogicGate(true);

    public LogicGate gate() { return gate; }
    public int size() { return positions.size(); }

    private static long cellKey(double x, double y, double z) {
        long cx = (long) Math.floor(x / CELL_EDGE);
        long cy = (long) Math.floor(y / CELL_EDGE);
        long cz = (long) Math.floor(z / CELL_EDGE);
        // 21 bits per axis, biased; cell coords within the world border are
        // about +-1.875M, far inside the +-2^20 range this packing holds.
        return ((cx + (1 << 20)) << 42) | ((cy + (1 << 20)) << 21) | (cz + (1 << 20));
    }

    public void put(long id, double x, double y, double z) {
        remove(id);
        positions.put(id, new Pos(x, y, z));
        cells.computeIfAbsent(cellKey(x, y, z), k -> new HashSet<>()).add(id);
    }

    public boolean remove(long id) {
        Pos old = positions.remove(id);
        if (old == null) return false;
        long key = cellKey(old.x(), old.y(), old.z());
        Set<Long> cell = cells.get(key);
        if (cell != null) {
            cell.remove(id);
            if (cell.isEmpty()) cells.remove(key);
        }
        return true;
    }

    /** Ids whose position lies in the closed box. Exact brute-force set. */
    public List<Long> queryBox(double minX, double minY, double minZ,
                               double maxX, double maxY, double maxZ) {
        List<Long> out = new ArrayList<>();
        if (!gate.isEnabled()) { // fail-open: brute force, same answer
            for (Map.Entry<Long, Pos> e : positions.entrySet()) {
                if (inside(e.getValue(), minX, minY, minZ, maxX, maxY, maxZ)) out.add(e.getKey());
            }
            gate.counters().countAllowed();
            return out;
        }
        long x0 = (long) Math.floor(minX / CELL_EDGE), x1 = (long) Math.floor(maxX / CELL_EDGE);
        long y0 = (long) Math.floor(minY / CELL_EDGE), y1 = (long) Math.floor(maxY / CELL_EDGE);
        long z0 = (long) Math.floor(minZ / CELL_EDGE), z1 = (long) Math.floor(maxZ / CELL_EDGE);
        for (long cx = x0; cx <= x1; cx++)
            for (long cy = y0; cy <= y1; cy++)
                for (long cz = z0; cz <= z1; cz++) {
                    long key = ((cx + (1 << 20)) << 42) | ((cy + (1 << 20)) << 21) | (cz + (1 << 20));
                    Set<Long> cell = cells.get(key);
                    if (cell == null) continue;
                    for (long id : cell) {
                        if (inside(positions.get(id), minX, minY, minZ, maxX, maxY, maxZ)) out.add(id);
                    }
                }
        gate.counters().countAllowed();
        return out;
    }

    public List<Long> queryRadius(double x, double y, double z, double radius) {
        List<Long> candidates = queryBox(x - radius, y - radius, z - radius,
                                         x + radius, y + radius, z + radius);
        double r2 = radius * radius;
        candidates.removeIf(id -> {
            Pos p = positions.get(id);
            double dx = p.x() - x, dy = p.y() - y, dz = p.z() - z;
            return dx * dx + dy * dy + dz * dz > r2;
        });
        return candidates;
    }

    private static boolean inside(Pos p, double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        return p.x() >= minX && p.x() <= maxX
            && p.y() >= minY && p.y() <= maxY
            && p.z() >= minZ && p.z() <= maxZ;
    }
}
