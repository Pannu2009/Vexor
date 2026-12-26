package com.arzh.vexor.client.render.model;

import com.arzh.vexor.client.render.core.LocalQuad;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * A {@link QuadSink} that converts each draft into a {@link LocalQuad} for
 * one block position inside a section and forwards it to the bake pipeline.
 *
 * <p>One sink instance serves one block position; create a new one per
 * block rather than mutating offsets, so sinks stay safe to use from a
 * single bake worker without synchronisation.
 */
public final class BakeQuadSink implements QuadSink {

    private final LocalQuadFactory factory;
    private final Consumer<LocalQuad> downstream;
    private final int blockOffsetX;
    private final int blockOffsetY;
    private final int blockOffsetZ;
    private int accepted;

    public BakeQuadSink(LocalQuadFactory factory, Consumer<LocalQuad> downstream,
                        int blockOffsetX, int blockOffsetY, int blockOffsetZ) {
        this.factory = Objects.requireNonNull(factory, "factory");
        this.downstream = Objects.requireNonNull(downstream, "downstream");
        this.blockOffsetX = checkOffset("blockOffsetX", blockOffsetX);
        this.blockOffsetY = checkOffset("blockOffsetY", blockOffsetY);
        this.blockOffsetZ = checkOffset("blockOffsetZ", blockOffsetZ);
    }

    @Override
    public void accept(QuadDraft quad) {
        Objects.requireNonNull(quad, "quad");
        LocalQuad converted = factory.create(quad, blockOffsetX, blockOffsetY, blockOffsetZ);
        downstream.accept(Objects.requireNonNull(converted, "factory returned null"));
        accepted++;
    }

    /** How many quads have been converted and forwarded. */
    public int acceptedCount() {
        return accepted;
    }

    private static int checkOffset(String name, int value) {
        // A section is 16 blocks per axis (Minecraft section size), so a
        // block offset inside it is 0..15.
        if (value < 0 || value > 15) {
            throw new IllegalArgumentException(name + " must be 0..15: " + value);
        }
        return value;
    }
}
