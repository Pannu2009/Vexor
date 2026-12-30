package com.arzh.vexor.dynamicfix.common.mixin.feature.blockentity_incorrect_thread;

import com.arzh.vexor.dynamicfix.util.ConcurrencySanitizingMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Guards the chunk block-entity table so mutations from a thread other than
 * the owning level thread are caught. Chunks built against a bare height
 * accessor (world generation) have no owning thread and stay untouched.
 */
@Mixin(ChunkAccess.class)
public class ChunkAccessMixin {
    @Shadow
    @Final
    @Mutable
    protected Map<BlockPos, BlockEntity> blockEntities;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vexor$guardBlockEntityTable(ChunkPos pos, UpgradeData upgradeData,
                                             LevelHeightAccessor heightAccessor, Registry biomeRegistry,
                                             long inhabitedTime, LevelChunkSection[] sections,
                                             BlendingData blendingData, CallbackInfo ci) {
        if (!(heightAccessor instanceof Level level)) {
            return;
        }
        Thread owner = ((LevelThreadAccessor) level).getThread();
        this.blockEntities = new ConcurrencySanitizingMap<>(this.blockEntities, owner);
    }
}
