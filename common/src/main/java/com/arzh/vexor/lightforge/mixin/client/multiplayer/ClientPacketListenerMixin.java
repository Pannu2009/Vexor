package com.arzh.vexor.lightforge.mixin.client.multiplayer;

import com.arzh.vexor.lightforge.common.light.ForgeLightLightingProvider;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientPacketListener.class, priority = 1001)
public abstract class ClientPacketListenerMixin implements ClientGamePacketListener {

    @Shadow
    private ClientLevel level;

    @Shadow
    protected abstract void applyLightData(int chunkX, int chunkZ,
                                           ClientboundLightUpdatePacketData data);

    @Redirect(method = "handleLightUpdatePacket",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"))
    private void callUpdateImmediately(ClientLevel instance, Runnable runnable) {
        runnable.run();
    }

    @Redirect(method = "readSectionList",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/minecraft/world/level/lighting/LevelLightEngine;queueSectionData(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/SectionPos;Lnet/minecraft/world/level/chunk/DataLayer;)V"))
    private void loadLightDataHook(LevelLightEngine lightEngine, LightLayer lightType,
                                   SectionPos pos, @Nullable DataLayer nibble) {
        ((ForgeLightLightingProvider) lightEngine).clientUpdateLight(lightType, pos, nibble, true);
    }

    @Redirect(method = "handleForgetLevelChunk",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;queueLightRemoval(Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;)V"))
    private void unloadLightDataHook(ClientPacketListener instance,
                                     ClientboundForgetLevelChunkPacket packet) {
        if (this.level != null) {
            LevelLightEngine engine = this.level.getLightEngine();
            ((ForgeLightLightingProvider) engine).clientRemoveLightData(packet.pos());
        }
    }

    @Redirect(method = "handleLevelChunkWithLight",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"))
    private void postChunkLoadHookRedirect(ClientLevel instance, Runnable runnable) {
        runnable.run();
    }

    @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
    private void postChunkLoadHook(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        if (this.level == null) {
            return;
        }
        int chunkX = packet.getX();
        int chunkZ = packet.getZ();
        LevelChunk chunk = this.level.getChunkSource()
                .getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk != null) {
            LevelLightEngine engine = this.level.getLightEngine();
            ((ForgeLightLightingProvider) engine)
                    .clientChunkLoad(new ChunkPos(chunkX, chunkZ), chunk);
        }
    }
}
