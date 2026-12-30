package com.arzh.vexor.lightforge.mixin.common.chunk;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin implements ExtendedChunk {

    @Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",
            at = @At("TAIL"))
    public void onTransitionToFull(ServerLevel serverLevel, ProtoChunk protoChunk,
                                   LevelChunk.PostLoadProcessor postLoadProcessor, CallbackInfo ci) {
        ExtendedChunk from = (ExtendedChunk) protoChunk;
        ExtendedChunk self = (ExtendedChunk) (Object) this;
        self.setBlockNibbles(from.getBlockNibbles());
        self.setSkyNibbles(from.getSkyNibbles());
        self.setBlockEmptinessMap(from.getBlockEmptinessMap());
        self.setSkyEmptinessMap(from.getSkyEmptinessMap());
    }

    @Redirect(method = "setBlockState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/ChunkSkyLightSources;update(Lnet/minecraft/world/level/BlockGetter;III)Z"))
    private boolean skipLightSources(ChunkSkyLightSources instance, BlockGetter blockGetter,
                                     int x, int y, int z) {
        return false;
    }
}
