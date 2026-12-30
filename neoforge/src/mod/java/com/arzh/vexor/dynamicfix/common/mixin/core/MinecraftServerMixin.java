package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.duck.ITimeTrackingServer;
import com.arzh.vexor.dynamicfix.neoforge.load.MinecraftServerReloadTracker;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin implements ITimeTrackingServer {
    private long dynamicfix$lastTickStartTime = -1L;

    @Override
    public long dynamicfix$getLastTickStartTime() {
        return this.dynamicfix$lastTickStartTime;
    }

    @Inject(method = "reloadResources", at = @At("HEAD"))
    private void dynamicfix$reloadBegan(
            Collection<String> selectedPackIds,
            CallbackInfoReturnable<CompletableFuture<Void>> callback) {
        MinecraftServerReloadTracker.ACTIVE_RELOADS += 1;
    }

    // Chain the bookkeeping onto the reload future itself so the counter
    // drops on the server thread once the reload actually finishes.
    @ModifyExpressionValue(
            method = "reloadResources",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;thenAcceptAsync(Ljava/util/function/Consumer;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
                    ordinal = 0))
    private CompletableFuture<Void> dynamicfix$reloadFinished(CompletableFuture<Void> reloadFuture) {
        Executor serverThread = (Executor) this;
        return reloadFuture.thenAcceptAsync(
                ignored -> MinecraftServerReloadTracker.ACTIVE_RELOADS -= 1, serverThread);
    }

    @Inject(
            method = "runServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/MinecraftServer;tickServer(Ljava/util/function/BooleanSupplier;)V"))
    private void dynamicfix$stampTickStart(CallbackInfo callback) {
        this.dynamicfix$lastTickStartTime = Util.getMillis();
    }
}
