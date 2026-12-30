package com.arzh.vexor.mindtrim;

import java.util.Optional;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;

/**
 * Vanilla look control with the desired head pitch/yaw computed through
 * {@link AngleTable} instead of the exact arctangent. Everything else
 * (turn speed limits, cooldown, smoothing) is inherited unchanged.
 */
public class TrimmedLookControl extends LookControl {

    private static final double RADIANS_TO_DEGREES = 180.0 / Math.PI;

    public TrimmedLookControl(Mob mob) {
        super(mob);
    }

    @Override
    protected Optional<Float> getXRotD() {
        double dx = this.wantedX - this.mob.getX();
        double dy = this.wantedY - (this.mob.getY() + this.mob.getEyeHeight());
        double dz = this.wantedZ - this.mob.getZ();
        double horizontal = Mth.sqrt((float) (dx * dx + dz * dz));
        return Optional.of((float) (-AngleTable.atan2(dy, horizontal) * RADIANS_TO_DEGREES));
    }

    @Override
    protected Optional<Float> getYRotD() {
        double dx = this.wantedX - this.mob.getX();
        double dz = this.wantedZ - this.mob.getZ();
        return Optional.of((float) (AngleTable.atan2(dz, dx) * RADIANS_TO_DEGREES) - 90.0F);
    }

    /** Adopts the pending look target and limits of the controller being replaced. */
    public void adoptStateFrom(LookControl previous) {
        this.wantedX = previous.getWantedX();
        this.wantedY = previous.getWantedY();
        this.wantedZ = previous.getWantedZ();
        this.lookAtCooldown = previous.lookAtCooldown;
        this.xMaxRotAngle = previous.xMaxRotAngle;
        this.yMaxRotSpeed = previous.yMaxRotSpeed;
    }
}
