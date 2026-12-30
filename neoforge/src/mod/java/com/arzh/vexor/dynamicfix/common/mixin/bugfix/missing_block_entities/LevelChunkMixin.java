package com.arzh.vexor.dynamicfix.common.mixin.bugfix.missing_block_entities;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After a chunk packet lands on a remote client, creates block entities for
 * blocks that should have one but arrived without it.
 */
@Mixin(LevelChunk.class)
@ClientOnlyMixin
public abstract class LevelChunkMixin extends ChunkAccess {
    @Shadow
    @Final
    private Level level;

    @Shadow
    @Nullable
    public abstract BlockEntity getBlockEntity(BlockPos pos, LevelChunk.EntityCreationType creationType);

    public LevelChunkMixin(ChunkPos chunkPos, UpgradeData upgradeData, LevelHeightAccessor levelHeightAccessor,
                           Registry<Biome> biomeRegistry, long inhabitedTime,
                           @Nullable LevelChunkSection[] sections, @Nullable BlendingData blendingData) {
        super(chunkPos, upgradeData, levelHeightAccessor, biomeRegistry, inhabitedTime, sections, blendingData);
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void dynamicfix$checkPacketBlockEntities(CallbackInfo ci) {
        // Singleplayer / integrated server data is authoritative already.
        if (!this.level.isClientSide || Minecraft.getInstance().isLocalServer()) {
            return;
        }
        for (int index = 0; index < this.sections.length; index++) {
            LevelChunkSection section = this.sections[index];
            try {
                boolean worthScanning = !section.hasOnlyAir()
                        && section.maybeHas(BlockBehaviour.BlockStateBase::hasBlockEntity);
                if (worthScanning) {
                    dynamicfix$scanSection(section, index);
                }
            } catch (Exception failure) {
                DynamicFix.LOGGER.error("Exception validating data in chunk", failure);
                return;
            }
        }
    }

    @Unique
    private void dynamicfix$scanSection(LevelChunkSection section, int sectionIndex) {
        int baseX = this.chunkPos.x << 4;
        int baseZ = this.chunkPos.z << 4;
        int baseY = this.getSectionYFromSectionIndex(sectionIndex) << 4;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int localY = 0; localY < 16; localY++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                for (int localX = 0; localX < 16; localX++) {
                    BlockState state = section.getBlockState(localX, localY, localZ);
                    if (!state.hasBlockEntity()) {
                        continue;
                    }
                    cursor.set(baseX + localX, baseY + localY, baseZ + localZ);
                    dynamicfix$ensureBlockEntity(state, cursor);
                }
            }
        }
    }

    @Unique
    private void dynamicfix$ensureBlockEntity(BlockState state, BlockPos.MutableBlockPos pos) {
        if (this.blockEntities.containsKey(pos) || this.pendingBlockEntities.containsKey(pos)) {
            return;
        }
        BlockEntity created = this.getBlockEntity(pos.immutable(), LevelChunk.EntityCreationType.IMMEDIATE);
        if (created != null && DynamicFix.LOGGER.isDebugEnabled()) {
            DynamicFix.LOGGER.debug("Created missing block entity for {} at {}",
                    state.getBlock().toString(), pos.toShortString());
        }
    }
}
