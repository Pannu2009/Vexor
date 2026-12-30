package com.arzh.vexor.chronicx.gpu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * An immutable descriptor for one draw call against arena-backed buffers.
 *
 * <p>A {@code DrawBatch} is pure data: it says which slice of the vertex buffer
 * (and optionally the index buffer) to draw, with which primitive topology, how
 * many instances, and which shader/material state it needs. It holds no GPU
 * handles, so batches can be built on worker threads, sorted, culled, and merged
 * before the render thread turns the survivors into API calls.
 *
 * <h2>Conventions</h2>
 * <ul>
 *   <li>Offsets are in <b>elements</b>, not bytes: {@code firstVertex} counts
 *       vertices, {@code firstIndex} counts indices. Element offsets are what
 *       most draw APIs take, and they stay valid if the vertex stride changes.
 *       (The {@link BufferArena} works in bytes; dividing an allocation offset
 *       by the stride gives the element offset.)</li>
 *   <li>A batch is <b>indexed</b> when {@code indexCount > 0}; then
 *       {@code vertexCount} is informational (the size of the vertex range the
 *       indices reference) and {@code baseVertex} is added to every index.
 *       Otherwise the draw is a plain vertex range starting at
 *       {@code firstVertex}.</li>
 *   <li>{@code shaderId} and {@code materialId} are opaque integers owned by the
 *       caller's state tables. They exist here so batches can be sorted to group
 *       equal state together and minimise pipeline switches.</li>
 *   <li>{@code sortKey} is a caller-defined ordering hint (depth for transparent
 *       passes, layer for UI, and so on). {@link #sortByState(List)} ignores it
 *       and sorts purely for state grouping; {@link #sortByKey(List)} honours it
 *       first. Pick per pass: opaque geometry usually wants state grouping,
 *       transparent geometry usually wants depth order.</li>
 * </ul>
 *
 * <p>Build instances through {@link Builder}; validation happens in
 * {@link Builder#build()} so a constructed {@code DrawBatch} is always drawable
 * in shape (counts positive, topology counts consistent, offsets non-negative).
 * Whether the referenced buffer ranges actually exist is the caller's concern,
 * since only the caller knows the buffer sizes.
 */
public final class DrawBatch {

    /** Primitive topology for a draw. */
    public enum Primitive {
        POINTS(1),
        LINES(2),
        LINE_STRIP(1),
        TRIANGLES(3),
        TRIANGLE_STRIP(1),
        TRIANGLE_FAN(1);

        private final int verticesPerPrimitive;

        Primitive(int verticesPerPrimitive) {
            this.verticesPerPrimitive = verticesPerPrimitive;
        }

        /**
         * Vertices consumed per primitive for list topologies (POINTS, LINES,
         * TRIANGLES). Strip/fan topologies report 1 because each additional
         * vertex after the first few adds one primitive; use
         * {@link #primitiveCount(int)} for exact counts.
         */
        public int verticesPerPrimitive() {
            return verticesPerPrimitive;
        }

        /** How many primitives a draw of {@code elementCount} elements produces. */
        public int primitiveCount(int elementCount) {
            if (elementCount <= 0) {
                return 0;
            }
            switch (this) {
                case POINTS:
                    return elementCount;
                case LINES:
                    return elementCount / 2;
                case LINE_STRIP:
                    return elementCount - 1;
                case TRIANGLES:
                    return elementCount / 3;
                case TRIANGLE_STRIP:
                case TRIANGLE_FAN:
                    return Math.max(0, elementCount - 2);
                default:
                    throw new AssertionError("unhandled primitive " + this);
            }
        }

        /** Minimum element count for a draw of this topology to produce anything. */
        public int minimumElements() {
            switch (this) {
                case POINTS:
                    return 1;
                case LINES:
                case LINE_STRIP:
                    return 2;
                case TRIANGLES:
                case TRIANGLE_STRIP:
                case TRIANGLE_FAN:
                    return 3;
                default:
                    throw new AssertionError("unhandled primitive " + this);
            }
        }

        /**
         * True if {@code elementCount} is a legal count for this topology:
         * at least the minimum, and an exact multiple for list topologies.
         */
        public boolean isValidElementCount(int elementCount) {
            if (elementCount < minimumElements()) {
                return false;
            }
            switch (this) {
                case LINES:
                    return elementCount % 2 == 0;
                case TRIANGLES:
                    return elementCount % 3 == 0;
                default:
                    return true;
            }
        }
    }

    private final Primitive primitive;
    private final long firstVertex;
    private final int vertexCount;
    private final long firstIndex;
    private final int indexCount;
    private final int baseVertex;
    private final int instanceCount;
    private final int shaderId;
    private final int materialId;
    private final long sortKey;

    private DrawBatch(Builder builder) {
        this.primitive = builder.primitive;
        this.firstVertex = builder.firstVertex;
        this.vertexCount = builder.vertexCount;
        this.firstIndex = builder.firstIndex;
        this.indexCount = builder.indexCount;
        this.baseVertex = builder.baseVertex;
        this.instanceCount = builder.instanceCount;
        this.shaderId = builder.shaderId;
        this.materialId = builder.materialId;
        this.sortKey = builder.sortKey;
    }

    public Primitive primitive() {
        return primitive;
    }

    /** First vertex (element offset) for non-indexed draws. */
    public long firstVertex() {
        return firstVertex;
    }

    /** Vertices in the referenced range. The draw count for non-indexed draws. */
    public int vertexCount() {
        return vertexCount;
    }

    /** First index (element offset) for indexed draws. */
    public long firstIndex() {
        return firstIndex;
    }

    /** Indices to draw; 0 means this is a non-indexed draw. */
    public int indexCount() {
        return indexCount;
    }

    /** Added to every index in an indexed draw. May be negative in some APIs; kept >= 0 here. */
    public int baseVertex() {
        return baseVertex;
    }

    public int instanceCount() {
        return instanceCount;
    }

    public int shaderId() {
        return shaderId;
    }

    public int materialId() {
        return materialId;
    }

    public long sortKey() {
        return sortKey;
    }

    public boolean isIndexed() {
        return indexCount > 0;
    }

    /** Elements the GPU will process per instance: indices if indexed, else vertices. */
    public int elementCount() {
        return isIndexed() ? indexCount : vertexCount;
    }

    /** Primitives produced per instance. */
    public int primitiveCount() {
        return primitive.primitiveCount(elementCount());
    }

    /** Primitives produced across all instances. */
    public long totalPrimitiveCount() {
        return (long) primitiveCount() * (long) instanceCount;
    }

    /** A copy of this batch with a different sort key (e.g. updated depth). */
    public DrawBatch withSortKey(long newSortKey) {
        return toBuilder().sortKey(newSortKey).build();
    }

    /** A builder pre-filled from this batch, for making a modified copy. */
    public Builder toBuilder() {
        return new Builder()
                .primitive(primitive)
                .firstVertex(firstVertex)
                .vertexCount(vertexCount)
                .firstIndex(firstIndex)
                .indexCount(indexCount)
                .baseVertex(baseVertex)
                .instanceCount(instanceCount)
                .shaderId(shaderId)
                .materialId(materialId)
                .sortKey(sortKey);
    }

    /**
     * Sort a copy of {@code batches} to group equal shader/material state
     * together (fewest pipeline switches), keeping the input list untouched.
     * Sort is stable, so equal-state batches keep their relative order.
     */
    public static List<DrawBatch> sortByState(List<DrawBatch> batches) {
        List<DrawBatch> sorted = new ArrayList<DrawBatch>(batches);
        Collections.sort(sorted, new Comparator<DrawBatch>() {
            @Override
            public int compare(DrawBatch a, DrawBatch b) {
                int byShader = Integer.compare(a.shaderId, b.shaderId);
                if (byShader != 0) {
                    return byShader;
                }
                int byMaterial = Integer.compare(a.materialId, b.materialId);
                if (byMaterial != 0) {
                    return byMaterial;
                }
                return a.primitive.compareTo(b.primitive);
            }
        });
        return sorted;
    }

    /**
     * Sort a copy of {@code batches} by {@link #sortKey()} first (depth, layer,
     * or whatever the caller encoded), then by state within equal keys.
     * The input list is untouched; the sort is stable.
     */
    public static List<DrawBatch> sortByKey(List<DrawBatch> batches) {
        List<DrawBatch> sorted = new ArrayList<DrawBatch>(batches);
        Collections.sort(sorted, new Comparator<DrawBatch>() {
            @Override
            public int compare(DrawBatch a, DrawBatch b) {
                int byKey = Long.compare(a.sortKey, b.sortKey);
                if (byKey != 0) {
                    return byKey;
                }
                int byShader = Integer.compare(a.shaderId, b.shaderId);
                if (byShader != 0) {
                    return byShader;
                }
                return Integer.compare(a.materialId, b.materialId);
            }
        });
        return sorted;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DrawBatch)) {
            return false;
        }
        DrawBatch that = (DrawBatch) other;
        return primitive == that.primitive
                && firstVertex == that.firstVertex
                && vertexCount == that.vertexCount
                && firstIndex == that.firstIndex
                && indexCount == that.indexCount
                && baseVertex == that.baseVertex
                && instanceCount == that.instanceCount
                && shaderId == that.shaderId
                && materialId == that.materialId
                && sortKey == that.sortKey;
    }

    @Override
    public int hashCode() {
        int result = primitive.hashCode();
        result = 31 * result + (int) (firstVertex ^ (firstVertex >>> 32));
        result = 31 * result + vertexCount;
        result = 31 * result + (int) (firstIndex ^ (firstIndex >>> 32));
        result = 31 * result + indexCount;
        result = 31 * result + baseVertex;
        result = 31 * result + instanceCount;
        result = 31 * result + shaderId;
        result = 31 * result + materialId;
        result = 31 * result + (int) (sortKey ^ (sortKey >>> 32));
        return result;
    }

    @Override
    public String toString() {
        if (isIndexed()) {
            return "DrawBatch{" + primitive + ", indices=" + indexCount
                    + " @ " + firstIndex + ", baseVertex=" + baseVertex
                    + ", instances=" + instanceCount
                    + ", shader=" + shaderId + ", material=" + materialId
                    + ", sortKey=" + sortKey + "}";
        }
        return "DrawBatch{" + primitive + ", vertices=" + vertexCount
                + " @ " + firstVertex + ", instances=" + instanceCount
                + ", shader=" + shaderId + ", material=" + materialId
                + ", sortKey=" + sortKey + "}";
    }

    /** Fluent builder. Defaults: TRIANGLES, 1 instance, shader/material 0, sortKey 0. */
    public static final class Builder {
        private Primitive primitive = Primitive.TRIANGLES;
        private long firstVertex = 0L;
        private int vertexCount = 0;
        private long firstIndex = 0L;
        private int indexCount = 0;
        private int baseVertex = 0;
        private int instanceCount = 1;
        private int shaderId = 0;
        private int materialId = 0;
        private long sortKey = 0L;

        public Builder primitive(Primitive primitive) {
            if (primitive == null) {
                throw new NullPointerException("primitive");
            }
            this.primitive = primitive;
            return this;
        }

        public Builder firstVertex(long firstVertex) {
            this.firstVertex = firstVertex;
            return this;
        }

        public Builder vertexCount(int vertexCount) {
            this.vertexCount = vertexCount;
            return this;
        }

        public Builder firstIndex(long firstIndex) {
            this.firstIndex = firstIndex;
            return this;
        }

        public Builder indexCount(int indexCount) {
            this.indexCount = indexCount;
            return this;
        }

        public Builder baseVertex(int baseVertex) {
            this.baseVertex = baseVertex;
            return this;
        }

        public Builder instanceCount(int instanceCount) {
            this.instanceCount = instanceCount;
            return this;
        }

        public Builder shaderId(int shaderId) {
            this.shaderId = shaderId;
            return this;
        }

        public Builder materialId(int materialId) {
            this.materialId = materialId;
            return this;
        }

        public Builder sortKey(long sortKey) {
            this.sortKey = sortKey;
            return this;
        }

        /**
         * Validate and build.
         *
         * @throws IllegalArgumentException if offsets are negative, counts are
         *         inconsistent with the topology, an indexed draw has no vertex
         *         range, a non-indexed draw has no vertices, or instance/state
         *         ids are out of range
         */
        public DrawBatch build() {
            if (firstVertex < 0L) {
                throw new IllegalArgumentException("firstVertex must be >= 0, got " + firstVertex);
            }
            if (firstIndex < 0L) {
                throw new IllegalArgumentException("firstIndex must be >= 0, got " + firstIndex);
            }
            if (vertexCount < 0) {
                throw new IllegalArgumentException("vertexCount must be >= 0, got " + vertexCount);
            }
            if (indexCount < 0) {
                throw new IllegalArgumentException("indexCount must be >= 0, got " + indexCount);
            }
            if (baseVertex < 0) {
                throw new IllegalArgumentException("baseVertex must be >= 0, got " + baseVertex);
            }
            if (instanceCount < 1) {
                throw new IllegalArgumentException("instanceCount must be >= 1, got "
                        + instanceCount);
            }
            if (shaderId < 0) {
                throw new IllegalArgumentException("shaderId must be >= 0, got " + shaderId);
            }
            if (materialId < 0) {
                throw new IllegalArgumentException("materialId must be >= 0, got " + materialId);
            }
            if (indexCount > 0) {
                if (vertexCount == 0) {
                    throw new IllegalArgumentException(
                            "indexed draw must declare the vertex range it references "
                                    + "(vertexCount > 0)");
                }
                if (!primitive.isValidElementCount(indexCount)) {
                    throw new IllegalArgumentException("indexCount " + indexCount
                            + " is not a valid " + primitive + " count");
                }
            } else {
                if (vertexCount == 0) {
                    throw new IllegalArgumentException(
                            "non-indexed draw must have vertexCount > 0");
                }
                if (!primitive.isValidElementCount(vertexCount)) {
                    throw new IllegalArgumentException("vertexCount " + vertexCount
                            + " is not a valid " + primitive + " count");
                }
                if (baseVertex != 0) {
                    throw new IllegalArgumentException(
                            "baseVertex only applies to indexed draws, got " + baseVertex);
                }
            }
            return new DrawBatch(this);
        }
    }
}
