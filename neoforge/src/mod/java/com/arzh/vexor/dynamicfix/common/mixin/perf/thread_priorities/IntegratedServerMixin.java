package com.arzh.vexor.dynamicfix.common.mixin.perf.thread_priorities;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.ChunkProgressListenerFactory;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lowers the integrated server thread below the render thread's priority. */
@Mixin(IntegratedServer.class)
@ClientOnlyMixin
public class IntegratedServerMixin {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$lowerServerThreadPriority(Thread thread, Minecraft client,
                                                      LevelStorageSource.LevelStorageAccess storage,
                                                      PackRepository packs, WorldStem stem, Services services,
                                                      ChunkProgressListenerFactory progressFactory,
                                                      CallbackInfo ci) {
        thread.setPriority(4);
    }
}
