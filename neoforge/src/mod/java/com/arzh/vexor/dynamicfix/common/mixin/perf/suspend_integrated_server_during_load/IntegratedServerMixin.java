package com.arzh.vexor.dynamicfix.common.mixin.perf.suspend_integrated_server_during_load;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.suspend_integrated_server_during_load.IDeferrableIntegratedServer;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.ChunkProgressListenerFactory;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Keeps the integrated server effectively paused while the client is still
 * loading in, while still servicing the network connection so login can
 * complete. Normal ticking resumes once the client reports it has joined.
 */
@Mixin(IntegratedServer.class)
@ClientOnlyMixin
public abstract class IntegratedServerMixin extends MinecraftServer implements IDeferrableIntegratedServer {

    @Shadow
    private boolean paused;

    @Unique
    private int dynamicfix$tickAttempts;

    @Unique
    private final AtomicBoolean dynamicfix$clientJoined = new AtomicBoolean(false);

    public IntegratedServerMixin(Thread serverThread, LevelStorageSource.LevelStorageAccess storageSource,
                                 PackRepository packRepository, WorldStem worldStem, Proxy proxy,
                                 DataFixer fixerUpper, Services services,
                                 ChunkProgressListenerFactory progressListenerFactory) {
        super(serverThread, storageSource, packRepository, worldStem, proxy, fixerUpper, services,
                progressListenerFactory);
    }

    @WrapOperation(method = "tickServer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isPaused()Z", ordinal = 0))
    private boolean dynamicfix$reportPausedUntilJoined(Minecraft client, Operation<Boolean> original) {
        return !this.dynamicfix$clientJoined.get() || original.call(client);
    }

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void dynamicfix$countTickAttempts(CallbackInfo ci) {
        this.dynamicfix$tickAttempts++;
    }

    @WrapWithCondition(method = "tickServer",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;tickServer(Ljava/util/function/BooleanSupplier;)V",
                    ordinal = 0))
    private boolean dynamicfix$holdFullTickWhileLoading(MinecraftServer server, BooleanSupplier hasTimeLeft) {
        boolean stillLoading = this.dynamicfix$tickAttempts >= 2
                && this.paused
                && !this.dynamicfix$clientJoined.get();
        if (!stillLoading) {
            return true;
        }
        var connection = this.getConnection();
        if (connection != null) {
            connection.tick();
        }
        return false;
    }

    @Override
    public void dynamicfix$markClientLoadFinished() {
        this.dynamicfix$clientJoined.set(true);
    }
}
