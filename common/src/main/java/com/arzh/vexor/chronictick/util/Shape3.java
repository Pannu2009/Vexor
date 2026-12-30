package com.arzh.vexor.chronictick.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Immutable voxel-shape value: a small set of axis-aligned boxes, usually
 * inside the unit cube (spec section 6.3). This is the pure-Java shape
 * algebra other ChronicTick lanes can cache and query; it knows nothing
 * about block states, so cache keys stay the caller's responsibility and
 * must capture everything the answer depends on.
 *
 * <p>Construction simplifies eagerly: degenerate boxes are dropped and
 * boxes that share a full face with identical extent on the other axes
 * are merged, so a shape assembled from slabs collapses towards its
 * minimal box list. Volume and full-cube coverage are computed exactly
 * by subdividing on every box face coordinate, never by summing box
 * volumes (which would double-count overlaps).
 */
public final class Shape3 {

    public static final Shape3 EMPTY = new Shape3(List.of());
    public static final Shape3 FULL_CUBE = new Shape3(List.of(Box3.UNIT_CUBE));

    private final List<Box3> boxes;
    private final Box3 bounds;
    private final double volume;

    private Shape3(List<Box3> simplified) {
        this.boxes = simplified;
        Box3 merged = Box3.EMPTY;
        for (Box3 box : simplified) {
            merged = merged.union(box);
        }
        this.bounds = merged;
        this.volume = computeVolume(simplified);
    }

    public static Shape3 of(Box3... boxes) {
        return new Shape3(simplify(List.of(boxes)));
    }

    public static Shape3 of(List<Box3> boxes) {
        return new Shape3(simplify(boxes));
    }

    /** Single box from corner coordinates (normalised like {@link Box3}). */
    public static Shape3 box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return of(new Box3(x1, y1, z1, x2, y2, z2));
    }

    /** Box given in sixteenths of a block, the usual partial-block unit. */
    public static Shape3 boxSixteenths(double x1, double y1, double z1,
                                       double x2, double y2, double z2) {
        return box(x1 / 16.0, y1 / 16.0, z1 / 16.0, x2 / 16.0, y2 / 16.0, z2 / 16.0);
    }

    public List<Box3> boxes() {
        return boxes;
    }

    public boolean isEmpty() {
        return boxes.isEmpty();
    }

    /** Tight bounding box, or {@link Box3#EMPTY} for the empty shape. */
    public Box3 bounds() {
        return bounds;
    }

    /** Exact covered volume (overlaps counted once). */
    public double volume() {
        return volume;
    }

    /**
     * True when the shape covers the whole unit cube with no gaps, even
     * if it was assembled from several partial boxes.
     */
    public boolean isFullCube() {
        return volume == 1.0 && bounds.equals(Box3.UNIT_CUBE)
                && boxes.stream().allMatch(Box3.UNIT_CUBE::contains);
    }

    public Shape3 union(Shape3 other) {
        if (isEmpty()) {
            return other;
        }
        if (other.isEmpty()) {
            return this;
        }
        List<Box3> combined = new ArrayList<>(boxes.size() + other.boxes.size());
        combined.addAll(boxes);
        combined.addAll(other.boxes);
        return new Shape3(simplify(combined));
    }

    public Shape3 intersect(Shape3 other) {
        if (isEmpty() || other.isEmpty()) {
            return EMPTY;
        }
        List<Box3> pieces = new ArrayList<>();
        for (Box3 a : boxes) {
            for (Box3 b : other.boxes) {
                Box3 overlap = a.intersection(b);
                if (!overlap.isEmpty()) {
                    pieces.add(overlap);
                }
            }
        }
        return pieces.isEmpty() ? EMPTY : new Shape3(simplify(pieces));
    }

    public boolean containsPoint(double x, double y, double z) {
        for (Box3 box : boxes) {
            if (box.containsPoint(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Positive-volume overlap with a query box (collision semantics). */
    public boolean intersects(Box3 query) {
        if (!bounds.intersects(query)) {
            return false;
        }
        for (Box3 box : boxes) {
            if (box.intersects(query)) {
                return true;
            }
        }
        return false;
    }

    /** This shape translated by an offset, e.g. into world coordinates. */
    public Shape3 move(double dx, double dy, double dz) {
        if (isEmpty() || (dx == 0 && dy == 0 && dz == 0)) {
            return this;
        }
        List<Box3> moved = new ArrayList<>(boxes.size());
        for (Box3 box : boxes) {
            moved.add(box.move(dx, dy, dz));
        }
        return new Shape3(moved);
    }

    /** A ray hit: entry parameter, hit point, and the axis of the face entered. */
    public record RayHit(double t, double x, double y, double z, int axis) {
    }

    /**
     * Nearest ray entry into any box of the shape, within
     * {@code maxDistance} measured along the (not necessarily unit)
     * direction vector. Axis is 0/1/2 for X/Y/Z, or -1 when the origin
     * starts inside the shape.
     */
    public Optional<RayHit> raycast(double ox, double oy, double oz,
                                    double dx, double dy, double dz, double maxDistance) {
        RayHit best = null;
        for (Box3 box : boxes) {
            var entry = box.rayEntry(ox, oy, oz, dx, dy, dz);
            if (entry.isEmpty()) {
                continue;
            }
            double t = entry.getAsDouble();
            if (t > maxDistance || (best != null && t >= best.t())) {
                continue;
            }
            double hx = ox + dx * t;
            double hy = oy + dy * t;
            double hz = oz + dz * t;
            int axis = -1;
            if (t > 0) {
                // The entered face is the one the hit point lies on while
                // moving against that axis' outward normal.
                if (dx != 0 && (near(hx, box.minX) || near(hx, box.maxX))) {
                    axis = 0;
                } else if (dy != 0 && (near(hy, box.minY) || near(hy, box.maxY))) {
                    axis = 1;
                } else if (dz != 0 && (near(hz, box.minZ) || near(hz, box.maxZ))) {
                    axis = 2;
                }
            }
            best = new RayHit(t, hx, hy, hz, axis);
        }
        return Optional.ofNullable(best);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    // ---- simplification and exact volume ---------------------------------

    private static List<Box3> simplify(List<Box3> input) {
        List<Box3> work = new ArrayList<>();
        for (Box3 box : input) {
            if (box != null && !box.isEmpty() && !work.contains(box)) {
                work.add(box);
            }
        }
        boolean mergedAny = true;
        while (mergedAny) {
            mergedAny = false;
            outer:
            for (int i = 0; i < work.size(); i++) {
                for (int j = i + 1; j < work.size(); j++) {
                    Box3 merged = tryMerge(work.get(i), work.get(j));
                    if (merged != null) {
                        work.set(i, merged);
                        work.remove(j);
                        mergedAny = true;
                        break outer;
                    }
                }
            }
        }
        return List.copyOf(work);
    }

    /** Merge two boxes sharing a full face; null when they cannot merge exactly. */
    private static Box3 tryMerge(Box3 a, Box3 b) {
        if (a.minY == b.minY && a.maxY == b.maxY && a.minZ == b.minZ && a.maxZ == b.maxZ
                && (a.maxX == b.minX || b.maxX == a.minX)) {
            return new Box3(Math.min(a.minX, b.minX), a.minY, a.minZ,
                    Math.max(a.maxX, b.maxX), a.maxY, a.maxZ);
        }
        if (a.minX == b.minX && a.maxX == b.maxX && a.minZ == b.minZ && a.maxZ == b.maxZ
                && (a.maxY == b.minY || b.maxY == a.minY)) {
            return new Box3(a.minX, Math.min(a.minY, b.minY), a.minZ,
                    a.maxX, Math.max(a.maxY, b.maxY), a.maxZ);
        }
        if (a.minX == b.minX && a.maxX == b.maxX && a.minY == b.minY && a.maxY == b.maxY
                && (a.maxZ == b.minZ || b.maxZ == a.minZ)) {
            return new Box3(a.minX, a.minY, Math.min(a.minZ, b.minZ),
                    a.maxX, a.maxY, Math.max(a.maxZ, b.maxZ));
        }
        return null;
    }

    /**
     * Exact volume by face-coordinate subdivision: every cell of the grid
     * formed by all box faces is either wholly inside or wholly outside
     * each box, so testing cell centres is exact.
     */
    private static double computeVolume(List<Box3> boxes) {
        if (boxes.isEmpty()) {
            return 0.0;
        }
        if (boxes.size() == 1) {
            return boxes.get(0).volume();
        }
        TreeSet<Double> xs = new TreeSet<>();
        TreeSet<Double> ys = new TreeSet<>();
        TreeSet<Double> zs = new TreeSet<>();
        for (Box3 box : boxes) {
            xs.add(box.minX);
            xs.add(box.maxX);
            ys.add(box.minY);
            ys.add(box.maxY);
            zs.add(box.minZ);
            zs.add(box.maxZ);
        }
        List<Double> xList = new ArrayList<>(xs);
        List<Double> yList = new ArrayList<>(ys);
        List<Double> zList = new ArrayList<>(zs);
        double total = 0.0;
        for (int i = 0; i + 1 < xList.size(); i++) {
            for (int j = 0; j + 1 < yList.size(); j++) {
                for (int k = 0; k + 1 < zList.size(); k++) {
                    double cx = (xList.get(i) + xList.get(i + 1)) * 0.5;
                    double cy = (yList.get(j) + yList.get(j + 1)) * 0.5;
                    double cz = (zList.get(k) + zList.get(k + 1)) * 0.5;
                    for (Box3 box : boxes) {
                        if (box.containsPoint(cx, cy, cz)) {
                            total += (xList.get(i + 1) - xList.get(i))
                                    * (yList.get(j + 1) - yList.get(j))
                                    * (zList.get(k + 1) - zList.get(k));
                            break;
                        }
                    }
                }
            }
        }
        return total;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Shape3 shape && boxes.equals(shape.boxes);
    }

    @Override
    public int hashCode() {
        return boxes.hashCode();
    }

    @Override
    public String toString() {
        return "Shape3" + boxes;
    }
}
