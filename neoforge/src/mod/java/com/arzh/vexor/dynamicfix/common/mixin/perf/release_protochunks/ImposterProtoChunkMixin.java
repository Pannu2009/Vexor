package com.arzh.vexor.dynamicfix.common.mixin.perf.release_protochunks;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A read-only proto-chunk wrapper must not hand out the live level's block
 * entities during worldgen; report them as absent instead.
 */
@Mixin(ImposterProtoChunk.class)
public class ImposterProtoChunkMixin {
    @Shadow
    @Final
    private boolean allowWrites;

    @ModifyExpressionValue(method = "getBlockEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity dynamicfix$hideLiveBlockEntity(BlockEntity found,
                                                       @Local(ordinal = 0, argsOnly = true) BlockPos pos) {
        boolean leaksLiveEntity = !this.allowWrites && found != null && found.getLevel() != null;
        if (!leaksLiveEntity) {
            return found;
        }
        DynamicFix.LOGGER.debug("Blocked accessing the main level BlockEntity at {} from the ImposterProtoChunk wrapper, as this is unsafe during worldgen.",
                pos, new Exception("Stacktrace"));
        return null;
    }
}
