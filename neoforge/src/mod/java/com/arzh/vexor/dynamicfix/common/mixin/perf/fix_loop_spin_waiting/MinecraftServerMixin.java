package com.arzh.vexor.dynamicfix.common.mixin.perf.fix_loop_spin_waiting;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/**
 * While the server is only waiting for the next tick to come due, park the
 * thread until then instead of spin-waiting on the task queue.
 */
@Mixin(value = MinecraftServer.class, priority = 500)
public abstract class MinecraftServerMixin extends BlockableEventLoop<Runnable> {
    @Shadow
    private long nextTickTimeNanos;

    @Unique
    private boolean dynamicfix$awaitingTick;

    protected MinecraftServerMixin(String name) {
        super(name);
    }

    @WrapOperation(method = "waitUntilNextTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;managedBlock(Ljava/util/function/BooleanSupplier;)V"))
    private void dynamicfix$markTickWait(MinecraftServer server, BooleanSupplier done,
                                         Operation<Void> original) {
        dynamicfix$awaitingTick = true;
        try {
            original.call(server, done);
        } finally {
            dynamicfix$awaitingTick = false;
        }
    }

    @WrapOperation(method = "waitForTasks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/thread/ReentrantBlockableEventLoop;waitForTasks()V"))
    private void dynamicfix$parkUntilTick(MinecraftServer server, Operation<Void> original) {
        if (dynamicfix$awaitingTick) {
            LockSupport.parkNanos("waiting for tasks", this.nextTickTimeNanos - Util.getNanos());
        } else {
            original.call(server);
        }
    }
}
