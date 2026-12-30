package com.arzh.vexor.ticktrim.mixin;

import com.arzh.vexor.ticktrim.TickGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
public abstract class ServerLevelTickMixin {

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"))
    private void vexor$onLevelTick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        TickGate.INSTANCE.beginLevelTick((ServerLevel) (Object) this);
    }

    @Inject(method = "tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"), cancellable = true)
    private void vexor$onEntityTick(Entity entity, CallbackInfo ci) {
        if (!TickGate.INSTANCE.entityMayTick(entity)) {
            ci.cancel();
        }
    }
}
