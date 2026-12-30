package com.arzh.vexor.chronictick.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Grid-bucketed spatial index for entity-style queries (spec section
 * 5.3): "what is inside this box" and "what is nearest to this point"
 * without scanning everything.
 *
 * <p>Parity rules baked into the implementation:
 * <ul>
 *   <li>Box membership is inclusive of faces, matching
 *       {@link Box3#containsPoint} — an entry exactly on the boundary
 *       is returned.</li>
 *   <li>Query results come back in insertion order, so any caller
 *       whose observable behaviour depends on ordering (first-hit
 *       selection) sees the same order a full scan would produce.</li>
 *   <li>Moving an entry keeps its original insertion sequence; only
 *       remove + re-insert assigns a new one.</li>
 * </ul>
 *
 * <p>Entries are points (their position); callers needing box-vs-box
 * tests filter the returned candidates with their own bounds. Not
 * thread-safe.
 */
public final class SpatialIndex<T> {

    /** One indexed entry: caller id, current position, payload. */
    public record Entry<T>(long id, double x, double y, double z, T value) {
    }

    private static final class Node<T> {
        final long id;
        final long sequence;
        double x;
        double y;
        double z;
        T value;
        long cellKey;

        Node(long id, long sequence, double x, double y, double z, T value, long cellKey) {
            this.id = id;
            this.sequence = sequence;
            this.x = x;
            this.y = y;
            this.z = z;
            this.value = value;
            this.cellKey = cellKey;
        }

        Entry<T> toEntry() {
            return new Entry<>(id, x, y, z, value);
        }
    }

    private final double cellSize;
    private final Map<Long, Node<T>> byId = new HashMap<>();
    private final Map<Long, List<Node<T>>> cells = new HashMap<>();
    private long nextSequence;

    /** Default 16-unit cells (one chunk column width). */
    public SpatialIndex() {
        this(16.0);
    }

    public SpatialIndex(double cellSize) {
        if (cellSize <= 0) {
            throw new IllegalArgumentException("cellSize must be positive");
        }
        this.cellSize = cellSize;
    }

    public int size() {
        return byId.size();
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    public boolean contains(long id) {
        return byId.containsKey(id);
    }

    /**
     * Inserts a new entry, or moves/updates the existing entry with the
     * same id (keeping its insertion sequence).
     */
    public void put(long id, double x, double y, double z, T value) {
        Node<T> node = byId.get(id);
        long cellKey = cellKeyFor(x, z);
        if (node == null) {
            node = new Node<>(id, nextSequence++, x, y, z, value, cellKey);
            byId.put(id, node);
            cells.computeIfAbsent(cellKey, key -> new ArrayList<>()).add(node);
            return;
        }
        node.x = x;
        node.y = y;
        node.z = z;
        node.value = value;
        if (node.cellKey != cellKey) {
            removeFromCell(node);
            node.cellKey = cellKey;
            cells.computeIfAbsent(cellKey, key -> new ArrayList<>()).add(node);
        }
    }

    public boolean remove(long id) {
        Node<T> node = byId.remove(id);
        if (node == null) {
            return false;
        }
        removeFromCell(node);
        return true;
    }

    public void clear() {
        byId.clear();
        cells.clear();
    }

    /**
     * Every entry whose point lies in {@code box} (faces inclusive), in
     * insertion order — identical, element for element, to filtering a
     * full insertion-ordered scan.
     */
    public List<Entry<T>> query(Box3 box) {
        List<Node<T>> matches = new ArrayList<>();
        if (!box.isEmpty()) {
            int minCellX = cellCoord(box.minX);
            int maxCellX = cellCoord(box.maxX);
            int minCellZ = cellCoord(box.minZ);
            int maxCellZ = cellCoord(box.maxZ);
            for (int cx = minCellX; cx <= maxCellX; cx++) {
                for (int cz = minCellZ; cz <= maxCellZ; cz++) {
                    List<Node<T>> cell = cells.get(PackedPos.packChunk(cx, cz));
                    if (cell == null) {
                        continue;
                    }
                    for (Node<T> node : cell) {
                        if (box.containsPoint(node.x, node.y, node.z)) {
                            matches.add(node);
                        }
                    }
                }
            }
        }
        matches.sort(Comparator.comparingLong(node -> node.sequence));
        List<Entry<T>> out = new ArrayList<>(matches.size());
        for (Node<T> node : matches) {
            out.add(node.toEntry());
        }
        return out;
    }

    /** Entries within {@code radius} (inclusive) of a point, insertion order. */
    public List<Entry<T>> queryRadius(double x, double y, double z, double radius) {
        Box3 box = Box3.around(x, y, z, radius, radius, radius);
        List<Entry<T>> candidates = query(box);
        candidates.removeIf(entry ->
                TickMath.distanceSquared(entry.x(), entry.y(), entry.z(), x, y, z) > radius * radius);
        return candidates;
    }

    /**
     * Nearest entry to a point within {@code maxRadius} (inclusive),
     * optionally filtered. Ties break towards the earlier-inserted
     * entry, matching a strict-less-than full scan. The search expands
     * over the bounding box of the radius, so it is exact, never an
     * approximation that could pick a different winner.
     */
    public Optional<Entry<T>> nearest(double x, double y, double z, double maxRadius,
                                      Predicate<T> filter) {
        double bestSquared = maxRadius * maxRadius;
        Node<T> best = null;
        Box3 box = Box3.around(x, y, z, maxRadius, maxRadius, maxRadius);
        int minCellX = cellCoord(box.minX);
        int maxCellX = cellCoord(box.maxX);
        int minCellZ = cellCoord(box.minZ);
        int maxCellZ = cellCoord(box.maxZ);
        for (int cx = minCellX; cx <= maxCellX; cx++) {
            for (int cz = minCellZ; cz <= maxCellZ; cz++) {
                List<Node<T>> cell = cells.get(PackedPos.packChunk(cx, cz));
                if (cell == null) {
                    continue;
                }
                for (Node<T> node : cell) {
                    if (filter != null && !filter.test(node.value)) {
                        continue;
                    }
                    double squared = TickMath.distanceSquared(node.x, node.y, node.z, x, y, z);
                    if (squared < bestSquared
                            || (squared == bestSquared && best == null)
                            || (squared == bestSquared && best != null && node.sequence < best.sequence)) {
                        // First branch also admits the exact-radius case
                        // via the best==null arm; later equal-distance
                        // entries only win when inserted earlier.
                        if (squared <= maxRadius * maxRadius) {
                            bestSquared = squared;
                            best = node;
                        }
                    }
                }
            }
        }
        return best == null ? Optional.empty() : Optional.of(best.toEntry());
    }

    public Optional<Entry<T>> nearest(double x, double y, double z, double maxRadius) {
        return nearest(x, y, z, maxRadius, null);
    }

    private int cellCoord(double coordinate) {
        return TickMath.floorToInt(coordinate / cellSize);
    }

    private long cellKeyFor(double x, double z) {
        return PackedPos.packChunk(cellCoord(x), cellCoord(z));
    }

    private void removeFromCell(Node<T> node) {
        List<Node<T>> cell = cells.get(node.cellKey);
        if (cell != null) {
            cell.remove(node);
            if (cell.isEmpty()) {
                cells.remove(node.cellKey);
            }
        }
    }
}
