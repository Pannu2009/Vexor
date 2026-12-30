package com.arzh.vexor.dynamicfix.common.mixin.bugfix.restore_old_dragon_movement;

import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(EnderDragon.class)
public class EnderDragonMixin {
    // The vertical component fed into the flight-target offset is scaled
    // back up by an order of magnitude, restoring the pre-1.14 descent rate
    // that the newer calculation effectively divided away.
    @ModifyArg(
            method = "aiStep",
            slice = @Slice(
                    from = @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/world/entity/boss/enderdragon/phases/DragonPhaseInstance;getFlyTargetLocation()Lnet/minecraft/world/phys/Vec3;")),
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0),
            index = 1)
    private double dynamicfix$scaleVerticalFlightOffset(double verticalOffset) {
        return 10.0D * verticalOffset;
    }
}
