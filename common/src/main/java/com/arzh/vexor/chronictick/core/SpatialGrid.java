package com.arzh.vexor.chronictick.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Uniform-grid spatial index for entities, keyed by a stable {@code long} id.
 *
 * <p>Own design notes:
 * <ul>
 *   <li>Space is cut into cubic cells of a caller-chosen size (pick roughly
 *       the common query radius). Each entity lives in exactly one cell;
 *       queries visit only the cells the query volume overlaps, then check
 *       exact distances, so results are exact, never approximate.</li>
 *   <li>Cell coordinates use floor division, so negative positions land in
 *       the correct cell instead of collapsing toward zero.</li>
 *   <li>{@link #move} is a no-op map-wise when an entity stays inside its
 *       cell — the common case for slow-moving entities — and only touches
 *       two cells when it crosses a boundary.</li>
 *   <li>Empty cells are dropped so memory tracks occupied space.</li>
 * </ul>
 *
 * <p>Not thread-safe: intended for the single ticking thread.
 *
 * @param <T> payload stored per entity (often the entity itself)
 */
public final class SpatialGrid<T> {

    /** One indexed entity and its current position. */
    public record Entry<T>(long id, T value, double x, double y, double z) {
    }

    private record Cell(int cx, int cy, int cz) {
    }

    private static final class Slot<T> {
        private T value;
        private double x;
        private double y;
        private double z;
        private Cell cell;

        Slot(T value, double x, double y, double z, Cell cell) {
            this.value = value;
            this.x = x;
            this.y = y;
            this.z = z;
            this.cell = cell;
        }
    }

    private final double cellSize;
    private final Map<Long, Slot<T>> byId = new HashMap<>();
    private final Map<Cell, Set<Long>> cells = new HashMap<>();

    public SpatialGrid(double cellSize) {
        if (!(cellSize > 0.0) || !Double.isFinite(cellSize)) {
            throw new IllegalArgumentException("cellSize must be positive and finite: " + cellSize);
        }
        this.cellSize = cellSize;
    }

    public double cellSize() {
        return cellSize;
    }

    public int size() {
        return byId.size();
    }

    public int occupiedCellCount() {
        return cells.size();
    }

    public boolean contains(long id) {
        return byId.containsKey(id);
    }

    /** Inserts an entity, or replaces its payload/position if the id exists. */
    public void put(long id, T value, double x, double y, double z) {
        Objects.requireNonNull(value, "value");
        requireFinite(x, y, z);
        Cell cell = cellOf(x, y, z);
        Slot<T> slot = byId.get(id);
        if (slot == null) {
            byId.put(id, new Slot<>(value, x, y, z, cell));
            cells.computeIfAbsent(cell, c -> new HashSet<>()).add(id);
            return;
        }
        slot.value = value;
        relocate(id, slot, cell, x, y, z);
    }

    /**
     * Updates an existing entity's position.
     *
     * @return false if the id is not indexed (caller decides whether that
     *         is a bug or a race with removal)
     */
    public boolean move(long id, double x, double y, double z) {
        requireFinite(x, y, z);
        Slot<T> slot = byId.get(id);
        if (slot == null) {
            return false;
        }
        relocate(id, slot, cellOf(x, y, z), x, y, z);
        return true;
    }

    /** @return the removed payload, or {@code null} if the id was absent */
    public T remove(long id) {
        Slot<T> slot = byId.remove(id);
        if (slot == null) {
            return null;
        }
        detach(id, slot.cell);
        return slot.value;
    }

    public void clear() {
        byId.clear();
        cells.clear();
    }

    /** Current entry for an id, or {@code null} if absent. */
    public Entry<T> get(long id) {
        Slot<T> slot = byId.get(id);
        return slot == null ? null : new Entry<>(id, slot.value, slot.x, slot.y, slot.z);
    }

    /** All entities within {@code radius} of a point (exact distance check). */
    public List<Entry<T>> queryRadius(double x, double y, double z, double radius) {
        List<Entry<T>> out = new ArrayList<>();
        forEachInRadius(x, y, z, radius, out::add);
        return out;
    }

    /** Allocation-light form of {@link #queryRadius} for per-tick callers. */
    public void forEachInRadius(double x, double y, double z, double radius,
                                Consumer<Entry<T>> action) {
        requireFinite(x, y, z);
        if (!(radius >= 0.0) || !Double.isFinite(radius)) {
            throw new IllegalArgumentException("radius must be >= 0 and finite: " + radius);
        }
        Objects.requireNonNull(action, "action");
        double radiusSq = radius * radius;
        forEachInBox(x - radius, y - radius, z - radius,
                x + radius, y + radius, z + radius, entry -> {
                    double dx = entry.x() - x;
                    double dy = entry.y() - y;
                    double dz = entry.z() - z;
                    if (dx * dx + dy * dy + dz * dz <= radiusSq) {
                        action.accept(entry);
                    }
                });
    }

    /** All entities inside an axis-aligned box (inclusive bounds). */
    public List<Entry<T>> queryBox(double minX, double minY, double minZ,
                                   double maxX, double maxY, double maxZ) {
        List<Entry<T>> out = new ArrayList<>();
        forEachInBox(minX, minY, minZ, maxX, maxY, maxZ, out::add);
        return out;
    }

    public void forEachInBox(double minX, double minY, double minZ,
                             double maxX, double maxY, double maxZ,
                             Consumer<Entry<T>> action) {
        requireFinite(minX, minY, minZ);
        requireFinite(maxX, maxY, maxZ);
        Objects.requireNonNull(action, "action");
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("box min must be <= max on every axis");
        }
        int cx0 = cellCoord(minX);
        int cy0 = cellCoord(minY);
        int cz0 = cellCoord(minZ);
        int cx1 = cellCoord(maxX);
        int cy1 = cellCoord(maxY);
        int cz1 = cellCoord(maxZ);

        // A huge query box over mostly-empty space is cheaper as a scan of
        // the id map than as a walk over billions of empty cells.
        long cellVolume = (long) (cx1 - cx0 + 1) * (cy1 - cy0 + 1) * (cz1 - cz0 + 1);
        if (cellVolume > Math.max(64L, byId.size() * 4L)) {
            for (Map.Entry<Long, Slot<T>> e : byId.entrySet()) {
                Slot<T> s = e.getValue();
                if (inside(s, minX, minY, minZ, maxX, maxY, maxZ)) {
                    action.accept(new Entry<>(e.getKey(), s.value, s.x, s.y, s.z));
                }
            }
            return;
        }

        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cy = cy0; cy <= cy1; cy++) {
                for (int cz = cz0; cz <= cz1; cz++) {
                    Set<Long> ids = cells.get(new Cell(cx, cy, cz));
                    if (ids == null) {
                        continue;
                    }
                    for (Long id : ids) {
                        Slot<T> s = byId.get(id);
                        if (s != null && inside(s, minX, minY, minZ, maxX, maxY, maxZ)) {
                            action.accept(new Entry<>(id, s.value, s.x, s.y, s.z));
                        }
                    }
                }
            }
        }
    }

    /** Nearest entity to a point within {@code maxRadius}, or {@code null}. */
    public Entry<T> nearest(double x, double y, double z, double maxRadius) {
        Entry<T> best = null;
        double bestSq = Double.POSITIVE_INFINITY;
        for (Entry<T> entry : queryRadius(x, y, z, maxRadius)) {
            double dx = entry.x() - x;
            double dy = entry.y() - y;
            double dz = entry.z() - z;
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < bestSq) {
                bestSq = dSq;
                best = entry;
            }
        }
        return best;
    }

    private static boolean inside(Slot<?> s, double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        return s.x >= minX && s.x <= maxX
                && s.y >= minY && s.y <= maxY
                && s.z >= minZ && s.z <= maxZ;
    }

    private void relocate(long id, Slot<T> slot, Cell newCell, double x, double y, double z) {
        slot.x = x;
        slot.y = y;
        slot.z = z;
        if (!newCell.equals(slot.cell)) {
            detach(id, slot.cell);
            cells.computeIfAbsent(newCell, c -> new HashSet<>()).add(id);
            slot.cell = newCell;
        }
    }

    private void detach(long id, Cell cell) {
        Set<Long> ids = cells.get(cell);
        if (ids != null) {
            ids.remove(id);
            if (ids.isEmpty()) {
                cells.remove(cell);
            }
        }
    }

    private Cell cellOf(double x, double y, double z) {
        return new Cell(cellCoord(x), cellCoord(y), cellCoord(z));
    }

    private int cellCoord(double v) {
        return (int) Math.floor(v / cellSize);
    }

    private static void requireFinite(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException(
                    "position must be finite: " + x + ", " + y + ", " + z);
        }
    }
}
