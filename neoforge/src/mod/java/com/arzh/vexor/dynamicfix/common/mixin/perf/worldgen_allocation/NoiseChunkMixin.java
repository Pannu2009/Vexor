package com.arzh.vexor.dynamicfix.common.mixin.perf.worldgen_allocation;

import com.arzh.vexor.dynamicfix.world.gen.MemoizingDensityVisitor;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Route density-function mapping through one memoising visitor per chunk. */
@Mixin(value = NoiseChunk.class, priority = 100)
public abstract class NoiseChunkMixin {
    @Shadow
    protected abstract DensityFunction wrap(DensityFunction densityFunction);

    @Unique
    private MemoizingDensityVisitor dynamicfix$visitor;

    @Unique
    private DensityFunction.Visitor dynamicfix$visitor() {
        if (dynamicfix$visitor == null) {
            dynamicfix$visitor = new MemoizingDensityVisitor(this::wrap);
        }
        return dynamicfix$visitor;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private DensityFunction.Visitor dynamicfix$memoiseRouter(DensityFunction.Visitor vanilla) {
        return dynamicfix$visitor();
    }

    @ModifyArg(method = {"<init>", "cachedClimateSampler"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction.Visitor dynamicfix$memoiseFunction(DensityFunction.Visitor vanilla) {
        return dynamicfix$visitor();
    }
}
