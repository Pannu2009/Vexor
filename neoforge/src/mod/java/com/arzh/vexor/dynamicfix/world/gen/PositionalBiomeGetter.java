package com.arzh.vexor.dynamicfix.world.gen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Lazily resolves the biome at a movable position, caching the result until
 * the position is updated again.
 */
public class PositionalBiomeGetter implements Supplier<Holder<Biome>> {
    private final Function<BlockPos, Holder<Biome>> lookup;
    private final BlockPos.MutableBlockPos position;
    private int pendingX;
    private int pendingY;
    private int pendingZ;
    private volatile Holder<Biome> cached;

    public PositionalBiomeGetter(Function<BlockPos, Holder<Biome>> biomeGetter,
                                 BlockPos.MutableBlockPos pos) {
        this.lookup = biomeGetter;
        this.position = pos;
    }

    public void update(int nextX, int nextY, int nextZ) {
        this.pendingX = nextX;
        this.pendingY = nextY;
        this.pendingZ = nextZ;
        this.cached = null;
    }

    @Override
    public Holder<Biome> get() {
        Holder<Biome> biome = cached;
        if (biome == null) {
            biome = lookup.apply(position.set(pendingX, pendingY, pendingZ));
            cached = biome;
        }
        return biome;
    }
}
