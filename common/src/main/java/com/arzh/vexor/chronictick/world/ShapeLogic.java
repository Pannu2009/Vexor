package com.arzh.vexor.chronictick.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Collision / voxel shape queries and block-state memoisation
 * (spec 6.3, 6.4).
 *
 * Fast paths exist only for provably empty and full-cube shapes.
 * Cached answers are keyed by everything the answer depends on —
 * block state identity, fluid presence and entity context — because a
 * cache that ignores a dependency is a parity bug, not a tuning issue.
 * All geometry is exact double maths; no approximation feeds gameplay.
 */
public final class ShapeLogic {
    private ShapeLogic() {}

    /** Axis-aligned box in block-local coordinates (usually 0..1). */
    public record Box(double minX, double minY, double minZ,
                      double maxX, double maxY, double maxZ) {
        public Box {
            if (!(minX <= maxX && minY <= maxY && minZ <= maxZ))
                throw new IllegalArgumentException("inverted box");
        }
        public static Box fullCube() { return new Box(0, 0, 0, 1, 1, 1); }
        public boolean isFullCube() {
            return minX == 0 && minY == 0 && minZ == 0
                    && maxX == 1 && maxY == 1 && maxZ == 1;
        }
        public boolean isDegenerate() {
            return minX == maxX || minY == maxY || minZ == maxZ;
        }
        public double volume() {
            return (maxX - minX) * (maxY - minY) * (maxZ - minZ);
        }
        /** Strict overlap: merely touching faces does not intersect. */
        public boolean intersects(Box o) {
            return minX < o.maxX && maxX > o.minX
                    && minY < o.maxY && maxY > o.minY
                    && minZ < o.maxZ && maxZ > o.minZ;
        }
        public boolean contains(double x, double y, double z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY
                    && z >= minZ && z <= maxZ;
        }
        public Box move(double dx, double dy, double dz) {
            return new Box(minX + dx, minY + dy, minZ + dz,
                    maxX + dx, maxY + dy, maxZ + dz);
        }
        /** Intersection, or null when the boxes do not overlap. */
        public Box intersection(Box o) {
            double x0 = Math.max(minX, o.minX), x1 = Math.min(maxX, o.maxX);
            double y0 = Math.max(minY, o.minY), y1 = Math.min(maxY, o.maxY);
            double z0 = Math.max(minZ, o.minZ), z1 = Math.min(maxZ, o.maxZ);
            if (x0 >= x1 || y0 >= y1 || z0 >= z1) return null;
            return new Box(x0, y0, z0, x1, y1, z1);
        }
    }

    /** A shape is a small list of boxes; empty list = empty shape. */
    public static final class Shape {
        private final List<Box> boxes;
        private Shape(List<Box> boxes) { this.boxes = List.copyOf(boxes); }

        public static Shape empty() { return new Shape(List.of()); }
        public static Shape fullCube() { return new Shape(List.of(Box.fullCube())); }
        public static Shape of(Box... boxes) {
            List<Box> kept = new ArrayList<>();
            for (Box b : boxes) if (b != null && !b.isDegenerate()) kept.add(b);
            return new Shape(kept);
        }

        public List<Box> boxes() { return boxes; }
        public boolean isEmpty() { return boxes.isEmpty(); }
        public boolean isFullCube() {
            return boxes.size() == 1 && boxes.get(0).isFullCube();
        }

        /** Union: concatenation is exact for collision/query purposes. */
        public Shape union(Shape other) {
            if (isEmpty()) return other;
            if (other.isEmpty() || isFullCube()) return this;
            if (other.isFullCube()) return other;
            List<Box> all = new ArrayList<>(boxes);
            all.addAll(other.boxes);
            return new Shape(all);
        }

        /** Intersection: every pairwise box intersection, empties dropped. */
        public Shape intersect(Shape other) {
            if (isEmpty() || other.isEmpty()) return empty();
            if (isFullCube()) return other;
            if (other.isFullCube()) return this;
            List<Box> out = new ArrayList<>();
            for (Box a : boxes)
                for (Box b : other.boxes) {
                    Box hit = a.intersection(b);
                    if (hit != null) out.add(hit);
                }
            return new Shape(out);
        }

        public boolean intersects(Box query) {
            for (Box b : boxes) if (b.intersects(query)) return true;
            return false;
        }

        public boolean contains(double x, double y, double z) {
            for (Box b : boxes) if (b.contains(x, y, z)) return true;
            return false;
        }

        /** Highest top face at (x,z), or -infinity when nothing is there.
         *  Used by step-up / standing-height style queries. */
        public double topYAt(double x, double z) {
            double top = Double.NEGATIVE_INFINITY;
            for (Box b : boxes) {
                if (x >= b.minX() && x <= b.maxX()
                        && z >= b.minZ() && z <= b.maxZ()) {
                    top = Math.max(top, b.maxY());
                }
            }
            return top;
        }

        /**
         * Raycast (slab method) against every box.
         * @return distance along the ray to the nearest hit, or
         *         {@code Double.POSITIVE_INFINITY} for no hit within
         *         {@code maxDistance}. A ray starting inside the shape
         *         reports distance 0.
         */
        public double raycast(double ox, double oy, double oz,
                              double dx, double dy, double dz,
                              double maxDistance) {
            double best = Double.POSITIVE_INFINITY;
            for (Box b : boxes) {
                double t = rayBox(b, ox, oy, oz, dx, dy, dz);
                if (t < best) best = t;
            }
            return best <= maxDistance ? best : Double.POSITIVE_INFINITY;
        }

        private static double rayBox(Box b, double ox, double oy, double oz,
                                     double dx, double dy, double dz) {
            double tMin = 0.0, tMax = Double.POSITIVE_INFINITY;
            double[][] axes = {
                    {ox, dx, b.minX(), b.maxX()},
                    {oy, dy, b.minY(), b.maxY()},
                    {oz, dz, b.minZ(), b.maxZ()}};
            for (double[] axis : axes) {
                double origin = axis[0], dir = axis[1];
                double lo = axis[2], hi = axis[3];
                if (dir == 0.0) {
                    if (origin < lo || origin > hi)
                        return Double.POSITIVE_INFINITY;
                } else {
                    double t1 = (lo - origin) / dir;
                    double t2 = (hi - origin) / dir;
                    if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
                    tMin = Math.max(tMin, t1);
                    tMax = Math.min(tMax, t2);
                    if (tMin > tMax) return Double.POSITIVE_INFINITY;
                }
            }
            return tMin;
        }
    }

    /**
     * Shape query cache. The key carries state id, fluid flag and a
     * caller-supplied context tag (entity kind, neighbour summary, …):
     * every dependency of the answer must be in the key (spec 6.3).
     */
    public static final class ShapeCache {
        public record Key(int stateId, boolean fluidPresent, String context) {
            public Key { if (context == null) context = ""; }
        }
        private final WorldConfig config;
        private final Map<Key, Shape> cache = new HashMap<>();

        public ShapeCache(WorldConfig config) {
            this.config = config == null ? new WorldConfig() : config;
        }

        public Shape get(Key key, java.util.function.Supplier<Shape> compute) {
            if (!config.shapeCacheActive()) return compute.get();
            Shape hit = cache.get(key);
            if (hit != null) return hit;
            Shape made = compute.get();
            if (made == null) throw new IllegalStateException("null shape");
            if (cache.size() > 8192) cache.clear(); // bounded, simple
            cache.put(key, made);
            return made;
        }

        public void invalidateState(int stateId) {
            cache.keySet().removeIf(k -> k.stateId() == stateId);
        }
        public void clear() { cache.clear(); }
        public int size() { return cache.size(); }
    }

    /**
     * Block-state property memoisation (spec 6.4): repeated property
     * reads and transitions for the same state instance are answered
     * from a per-state table. States are keyed by identity value supplied
     * by the caller (state id); returned transition targets are the
     * exact ids the uncached computation produced — identity semantics
     * are preserved, shared state is never mutated.
     */
    public static final class StateMemo {
        private record Transition(int stateId, String property, String value) {}
        private final Map<Transition, Integer> transitions = new HashMap<>();
        private final Map<String, String> properties = new HashMap<>();

        public int transition(int stateId, String property, String value,
                              java.util.function.IntSupplier compute) {
            Transition key = new Transition(stateId, property, value);
            Integer hit = transitions.get(key);
            if (hit != null) return hit;
            int made = compute.getAsInt();
            transitions.put(key, made);
            return made;
        }

        public String property(int stateId, String property,
                               java.util.function.Supplier<String> compute) {
            String key = stateId + "\0" + property;
            String hit = properties.get(key);
            if (hit != null) return hit;
            String made = compute.get();
            if (made != null) properties.put(key, made);
            return made;
        }

        public void clear() { transitions.clear(); properties.clear(); }
        public int size() { return transitions.size() + properties.size(); }
    }
}
