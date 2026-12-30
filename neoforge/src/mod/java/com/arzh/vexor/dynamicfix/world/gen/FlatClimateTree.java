package com.arzh.vexor.dynamicfix.world.gen;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import net.minecraft.world.level.biome.Climate;
import org.jetbrains.annotations.Nullable;

/**
 * A climate R-tree flattened into arrays in depth-first order. Each entry
 * holds the min/max bounds of its subtree on all seven axes plus the index
 * just past that subtree, so a nearest-leaf search is a single forward scan
 * that can skip whole subtrees whose bounds are already too far away.
 * Subtrees containing no leaves are left out entirely.
 */
public final class FlatClimateTree<T> {
    private static final int AXES = 7;

    /**
     * Axis visit order for distance accumulation: depth, continentalness,
     * erosion, weirdness, temperature, humidity, then the constant offset
     * axis. Checking the most selective axes first prunes sooner.
     */
    private static final int[] AXIS_ORDER = {4, 2, 3, 5, 0, 1, 6};

    /** Per entry, interleaved min/max for each axis in {@link #AXIS_ORDER}. */
    private final long[] bounds;

    /** Per entry, index just past its subtree; leaves point at the next entry. */
    private final int[] subtreeEnd;

    /** Per entry, the leaf it represents, or null for inner entries. */
    private final Climate.RTree.Leaf<T>[] leaves;

    private final Reference2IntOpenHashMap<Climate.RTree.Leaf<T>> indexByLeaf;

    private int filled;

    @SuppressWarnings("unchecked")
    private FlatClimateTree(int entryCount) {
        this.bounds = new long[entryCount * AXES * 2];
        this.subtreeEnd = new int[entryCount];
        this.leaves = new Climate.RTree.Leaf[entryCount];
        this.indexByLeaf = new Reference2IntOpenHashMap<>();
        this.indexByLeaf.defaultReturnValue(-1);
    }

    /**
     * Flattens {@code root}, reporting each leaf's flat index to
     * {@code indexAssigned}. Returns null when the tree holds no leaves.
     */
    @Nullable
    public static <T> FlatClimateTree<T> build(Climate.RTree.Node<T> root,
            Function<Climate.RTree.Node<T>, Climate.Parameter[]> parameterSpace,
            Function<Climate.RTree.SubTree<T>, Climate.RTree.Node<T>[]> children,
            ObjIntConsumer<Climate.RTree.Leaf<T>> indexAssigned) {
        int entryCount = countEntries(root, children);
        if (entryCount == 0) {
            return null;
        }
        FlatClimateTree<T> tree = new FlatClimateTree<>(entryCount);
        tree.append(root, parameterSpace, children, indexAssigned);
        return tree;
    }

    /** Entries the flattened form needs: every leaf, plus inner nodes that contain one. */
    private static <T> int countEntries(Climate.RTree.Node<T> node,
            Function<Climate.RTree.SubTree<T>, Climate.RTree.Node<T>[]> children) {
        if (!(node instanceof Climate.RTree.SubTree<T> subTree)) {
            return 1;
        }
        int below = 0;
        for (Climate.RTree.Node<T> child : children.apply(subTree)) {
            below += countEntries(child, children);
        }
        return below == 0 ? 0 : below + 1;
    }

    /**
     * Appends a node and its descendants depth-first. Returns false, leaving
     * no trace, for a subtree without leaves.
     */
    private boolean append(Climate.RTree.Node<T> node,
            Function<Climate.RTree.Node<T>, Climate.Parameter[]> parameterSpace,
            Function<Climate.RTree.SubTree<T>, Climate.RTree.Node<T>[]> children,
            ObjIntConsumer<Climate.RTree.Leaf<T>> indexAssigned) {
        int slot = this.filled++;
        Climate.Parameter[] space = parameterSpace.apply(node);
        int base = slot * AXES * 2;
        for (int axis = 0; axis < AXES; axis++) {
            Climate.Parameter range = space[AXIS_ORDER[axis]];
            this.bounds[base + axis * 2] = range.min();
            this.bounds[base + axis * 2 + 1] = range.max();
        }
        if (node instanceof Climate.RTree.SubTree<T> subTree) {
            boolean anyChildKept = false;
            for (Climate.RTree.Node<T> child : children.apply(subTree)) {
                anyChildKept |= append(child, parameterSpace, children, indexAssigned);
            }
            if (!anyChildKept) {
                this.filled = slot; // hand the slot back; the next node overwrites it
                return false;
            }
        } else {
            Climate.RTree.Leaf<T> leaf = (Climate.RTree.Leaf<T>) node;
            this.leaves[slot] = leaf;
            this.indexByLeaf.put(leaf, slot);
            indexAssigned.accept(leaf, slot);
        }
        this.subtreeEnd[slot] = this.filled;
        return true;
    }

    /** Distance from a target coordinate to a [min, max] range; zero inside it. */
    private static long outsideBy(long target, long min, long max) {
        if (target > max) {
            return target - max;
        }
        return target < min ? min - target : 0L;
    }

    /** Target coordinates in {@link #AXIS_ORDER}; the offset axis targets zero. */
    private static long[] orderedTarget(Climate.TargetPoint target) {
        return new long[] {
                target.depth(),
                target.continentalness(),
                target.erosion(),
                target.weirdness(),
                target.temperature(),
                target.humidity(),
                0L
        };
    }

    private long squaredDistance(int slot, long[] target) {
        int base = slot * AXES * 2;
        long total = 0L;
        for (int axis = 0; axis < AXES; axis++) {
            long gap = outsideBy(target[axis],
                    this.bounds[base + axis * 2], this.bounds[base + axis * 2 + 1]);
            total += gap * gap;
        }
        return total;
    }

    public Climate.RTree.Leaf<T> search(Climate.TargetPoint target,
            @Nullable Climate.RTree.Leaf<T> lastResult, int lastResultIndex) {
        return this.leaves[searchIndex(target, lastResult, lastResultIndex)];
    }

    /**
     * Index of the nearest leaf. The previous result, when given, seeds the
     * best distance so most of the tree prunes immediately. Ties keep the
     * earlier entry, matching a strict less-than comparison throughout.
     */
    public int searchIndex(Climate.TargetPoint target,
            @Nullable Climate.RTree.Leaf<T> lastResult, int lastResultIndex) {
        int entryCount = this.subtreeEnd.length;
        if (entryCount == 1) {
            return 0;
        }
        long[] wanted = orderedTarget(target);
        int best = -1;
        long bestDistance = Long.MAX_VALUE;
        if (lastResult != null) {
            boolean hintValid = lastResultIndex >= 0 && lastResultIndex < entryCount
                    && this.leaves[lastResultIndex] == lastResult;
            best = hintValid ? lastResultIndex : this.indexByLeaf.getInt(lastResult);
            if (best >= 0) {
                bestDistance = squaredDistance(best, wanted);
            }
        }
        // Entry 0 is the root; like vanilla, it is entered untested and the
        // scan proper starts at its first child.
        int slot = 1;
        while (slot < entryCount) {
            int base = slot * AXES * 2;
            long partial = 0L;
            boolean pruned = false;
            for (int axis = 0; axis < AXES; axis++) {
                long gap = outsideBy(wanted[axis],
                        this.bounds[base + axis * 2], this.bounds[base + axis * 2 + 1]);
                partial += gap * gap;
                if (partial >= bestDistance) {
                    pruned = true;
                    break;
                }
            }
            if (pruned) {
                slot = this.subtreeEnd[slot];
                continue;
            }
            // Within range on every axis. Leaves end one past themselves;
            // inner entries just descend into their children.
            if (this.subtreeEnd[slot] == slot + 1) {
                best = slot;
                bestDistance = partial;
            }
            slot++;
        }
        return best;
    }

    public Climate.RTree.Leaf<T> leaf(int index) {
        return this.leaves[index];
    }
}
