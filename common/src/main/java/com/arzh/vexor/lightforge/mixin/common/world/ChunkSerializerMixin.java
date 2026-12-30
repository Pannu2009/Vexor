package com.arzh.vexor.lightforge.mixin.common.world;

import com.arzh.vexor.lightforge.common.util.SaveUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public abstract class ChunkSerializerMixin {

    @Inject(method = "write", at = @At("RETURN"))
    private static void saveLightHook(ServerLevel world, ChunkAccess chunk,
                                      CallbackInfoReturnable<CompoundTag> cir) {
        SaveUtil.saveLightHook(world, chunk, cir.getReturnValue());
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void loadLightHook(ServerLevel serverLevel, PoiManager poiManager,
                                      RegionStorageInfo regionStorageInfo, ChunkPos chunkPos,
                                      CompoundTag compoundTag,
                                      CallbackInfoReturnable<ProtoChunk> cir) {
        ProtoChunk chunk = cir.getReturnValue();
        if (chunk != null) {
            SaveUtil.loadLightHook(serverLevel, chunkPos, compoundTag, chunk);
        }
    }
}
