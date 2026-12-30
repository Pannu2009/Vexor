package com.arzh.vexor.dynamicfix.common.mixin.bugfix.world_leaks;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Just before the client drops its level reference on disconnect, sever the
 * back-references that would otherwise keep the whole world reachable:
 * cached chunks, the light engine, and block entity tickers.
 */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public class MinecraftMixin {
    @Shadow
    @Nullable
    public ClientLevel level;

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V",
            at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
                    target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;"))
    private void dynamicfix$releaseLevelReferences(CallbackInfo ci) {
        ClientLevel leaving = this.level;
        if (leaving == null) {
            return;
        }
        try {
            AtomicReferenceArray<LevelChunk> storedChunks = leaving.getChunkSource().storage.chunks;
            for (int slot = storedChunks.length() - 1; slot >= 0; slot--) {
                storedChunks.set(slot, null);
            }
            leaving.getChunkSource().lightEngine =
                    new LevelLightEngine(leaving.getChunkSource(), false, false);
            leaving.blockEntityTickers.clear();
        } catch (RuntimeException failure) {
            DynamicFix.LOGGER.error("Exception clearing level data", failure);
        }
    }
}
