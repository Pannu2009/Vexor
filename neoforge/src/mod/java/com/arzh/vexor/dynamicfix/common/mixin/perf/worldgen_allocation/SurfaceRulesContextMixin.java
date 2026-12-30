package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import com.arzh.vexor.dynamicfix.world.gen.PositionalBiomeGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Replaces the per-position biome supplier with one reusable instance that
 * is repositioned on each update, avoiding a fresh allocation per block.
 */
@Mixin(targets = {"net/minecraft/world/level/levelgen/SurfaceRules$Context"}, priority = 100)
public class SurfaceRulesContextMixin {

    @Shadow
    private long lastUpdateY;

    @Shadow
    private int blockY;

    @Shadow
    private int waterHeight;

    @Shadow
    private int stoneDepthBelow;

    @Shadow
    private int stoneDepthAbove;

    @Shadow
    private Supplier<Holder<Biome>> biome;

    @Shadow
    @Final
    private Function<BlockPos, Holder<Biome>> biomeGetter;

    @Shadow
    @Final
    private BlockPos.MutableBlockPos pos;

    /**
     * @author Vexor DynamicFix
     * @reason Reuse a single positional biome getter instead of allocating per update.
     */
    @Overwrite
    public void updateY(int stoneDepthAbove, int stoneDepthBelow, int waterHeight,
                        int blockX, int blockY, int blockZ) {
        this.lastUpdateY++;
        Supplier<Holder<Biome>> getter = this.biome;
        if (getter == null) {
            getter = new PositionalBiomeGetter(this.biomeGetter, this.pos);
            this.biome = getter;
        }
        ((PositionalBiomeGetter) getter).update(blockX, blockY, blockZ);
        this.blockY = blockY;
        this.waterHeight = waterHeight;
        this.stoneDepthBelow = stoneDepthBelow;
        this.stoneDepthAbove = stoneDepthAbove;
    }
}
