/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 3.4, 4.1.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.Arrays;
import java.util.Objects;

/**
 * {@link CellView} backed by flat 18x18x18 arrays (section plus shell).
 * Defaults are the safe fallbacks: no model, not occluding, daylight, no
 * fluid. Instances are immutable; fill one with {@link Builder}.
 */
public final class ArrayCellView implements CellView {

    private static final int EXTENT = SIZE + 2;

    private final BakedModel[] models;
    private final boolean[] occluding;
    private final LightSample[] lights;
    private final FluidState[] fluids;

    private ArrayCellView(Builder b) {
        this.models = b.models.clone();
        this.occluding = b.occluding.clone();
        this.lights = b.lights.clone();
        this.fluids = b.fluids.clone();
    }

    private static int index(int x, int y, int z) {
        return ((y + 1) * EXTENT + (z + 1)) * EXTENT + (x + 1);
    }

    private static void checkRange(int x, int y, int z) {
        if (x < MIN || x > MAX || y < MIN || y > MAX || z < MIN || z > MAX) {
            throw new IllegalArgumentException(
                    "coordinate out of range [" + MIN + ".." + MAX + "]: "
                            + x + "," + y + "," + z);
        }
    }

    @Override
    public BakedModel modelAt(int x, int y, int z) {
        checkRange(x, y, z);
        return models[index(x, y, z)];
    }

    @Override
    public boolean occludes(int x, int y, int z) {
        checkRange(x, y, z);
        return occluding[index(x, y, z)];
    }

    @Override
    public LightSample lightAt(int x, int y, int z) {
        checkRange(x, y, z);
        return lights[index(x, y, z)];
    }

    @Override
    public FluidState fluidAt(int x, int y, int z) {
        checkRange(x, y, z);
        return fluids[index(x, y, z)];
    }

    public static ArrayCellView empty() {
        return new Builder().build();
    }

    /** Mutable filler for an immutable view. Not thread-safe. */
    public static final class Builder {
        private final BakedModel[] models = new BakedModel[EXTENT * EXTENT * EXTENT];
        private final boolean[] occluding = new boolean[EXTENT * EXTENT * EXTENT];
        private final LightSample[] lights = new LightSample[EXTENT * EXTENT * EXTENT];
        private final FluidState[] fluids = new FluidState[EXTENT * EXTENT * EXTENT];

        public Builder() {
            Arrays.fill(lights, LightSample.DAYLIGHT);
        }

        public Builder model(int x, int y, int z, BakedModel model) {
            checkRange(x, y, z);
            models[index(x, y, z)] = model;
            return this;
        }

        public Builder occludes(int x, int y, int z, boolean occludes) {
            checkRange(x, y, z);
            occluding[index(x, y, z)] = occludes;
            return this;
        }

        public Builder light(int x, int y, int z, LightSample light) {
            checkRange(x, y, z);
            lights[index(x, y, z)] = Objects.requireNonNull(light, "light");
            return this;
        }

        public Builder fluid(int x, int y, int z, FluidState fluid) {
            checkRange(x, y, z);
            fluids[index(x, y, z)] = fluid;
            return this;
        }

        /** Set every light in section and shell (e.g. a cave at block 0). */
        public Builder fillLight(LightSample light) {
            Arrays.fill(lights, Objects.requireNonNull(light, "light"));
            return this;
        }

        public ArrayCellView build() {
            return new ArrayCellView(this);
        }
    }
}
