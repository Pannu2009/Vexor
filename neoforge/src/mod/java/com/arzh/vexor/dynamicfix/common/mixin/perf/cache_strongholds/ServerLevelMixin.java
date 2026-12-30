package com.arzh.vexor.dynamicfix.common.mixin.perf.cache_strongholds;

import com.arzh.vexor.dynamicfix.duck.IChunkGenerator;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tells the structure state where this dimension's stronghold position cache
 * lives (and which server owns it) immediately before structures are
 * generated, so ring positions can be loaded from disk instead of searched.
 */
@Mixin(ServerLevel.class)
public class ServerLevelMixin {

    @WrapOperation(method = "<init>",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/ChunkGeneratorStructureState;ensureStructuresGenerated()V"))
    private void vexor$supplyCacheLocation(ChunkGeneratorStructureState instance, Operation<Void> original,
                                           @Local(ordinal = 0, argsOnly = true) LevelStorageSource.LevelStorageAccess storage,
                                           @Local(ordinal = 0, argsOnly = true) ResourceKey<Level> dimension,
                                           @Local(ordinal = 0, argsOnly = true) MinecraftServer server) {
        ((IChunkGenerator) instance).dynamicfix$setStrongholdCachePath(storage.getDimensionPath(dimension), server);
        original.call(instance);
    }
}
