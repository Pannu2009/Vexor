package com.arzh.vexor.tick.mc;

import com.arzh.vexor.tick.AdapterExemptions;
import com.arzh.vexor.tick.EntityFacts;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
// VERIFY L10-01: every import above against pinned 1.21.1 mappings
// (packages for TamableAnimal/AgeableMob/Boat moved across versions).

/**
 * Lane 10 Minecraft adapter: fills {@link EntityFacts} and
 * {@link AdapterExemptions} from a live entity. Common code (no client
 * types) so the server tick wiring and the client render wiring share
 * one exemption definition. Written from the behaviour spec; no other
 * mod's code, names or constants consulted.
 *
 * <p>Boss definition is a class list, because vanilla has no generic
 * "boss" flag: ender dragon, wither, warden, elder guardian. A modded
 * boss not in this list is only protected if named/targeting/hurt/near;
 * that limit is stated in the lane report, not hidden.
 */
public final class EntityFactsAdapter {

    private EntityFactsAdapter() {
    }

    /**
     * Facts for {@code entity}. {@code lastHurtTick} is in game time
     * (server: HurtTracker; client render: hurt-flash approximation),
     * {@code distanceSquared} is to the nearest relevant viewer, or NaN
     * when there is none (coordinator fails open on NaN).
     */
    public static EntityFacts facts(Entity entity, double distanceSquared,
                                    long lastHurtTick) {
        boolean player = entity instanceof Player;
        boolean boss = entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || entity instanceof Warden
                || entity instanceof ElderGuardian;
        boolean named = entity.hasCustomName();
        // VERIFY L10-02: Mob.isLeashed() exists in 1.21.1 (vs
        // getLeashHolder() != null) and is safe on both sides.
        boolean leashed = entity instanceof Mob mob && mob.isLeashed();
        // VERIFY L10-03: Entity.isVehicle()/isPassenger()/
        // getPassengers() names in 1.21.1 mappings.
        boolean inVehicle = entity.isPassenger() || entity.isVehicle()
                || !entity.getPassengers().isEmpty();
        return new EntityFacts(entity.getId(), distanceSquared,
                lastHurtTick, player, boss, named, leashed, inVehicle);
    }

    /** Adapter-level exemptions; any one means always run. */
    public static AdapterExemptions exemptions(Entity entity) {
        Mob mob = entity instanceof Mob m ? m : null;
        return new AdapterExemptions(
                !entity.isAlive() || entity.isRemoved(),
                mob != null && mob.getTarget() != null,
                mob != null && mob.isPersistenceRequired(),
                entity instanceof TamableAnimal tamable && tamable.isTame(),
                entity instanceof AgeableMob ageable && ageable.isBaby(),
                entity instanceof Projectile,
                entity instanceof ItemEntity
                        || entity instanceof ExperienceOrb,
                entity instanceof PrimedTnt
                        || entity instanceof FallingBlockEntity,
                entity instanceof Boat
                        || entity instanceof AbstractMinecart,
                // VERIFY L10-04: Entity.onGround() accessor name
                // (field vs method) and isInWater()/isInLava() in
                // 1.21.1. Airborne = not grounded, not swimming:
                // skipping would leave it hanging mid-air.
                !entity.onGround() && !entity.isInWater()
                        && !entity.isInLava(),
                // VERIFY L10-05: Entity.isGlowingTag() is common-side
                // in 1.21.1 (not client-only isCurrentlyGlowing()).
                entity.hasGlowingTag());
    }

    /**
     * Squared distance to the nearest non-spectator player in the
     * entity's level, or NaN when there is none (fail-open: a dimension
     * with no players throttles nothing).
     */
    public static double nearestPlayerDistanceSquared(Entity entity) {
        double best = Double.NaN;
        // VERIFY L10-06: Level.players() return type and
        // Player.isSpectator() / Entity.distanceToSqr(Entity) names.
        for (Player player : entity.level().players()) {
            if (player.isSpectator()) {
                continue;
            }
            double distSq = player.distanceToSqr(entity);
            if (Double.isNaN(best) || distSq < best) {
                best = distSq;
            }
        }
        return best;
    }

    /** Living-entity hurt flash, for the client render gate. */
    public static long clientLastHurtTick(Entity entity, long nowTick) {
        // VERIFY L10-07: LivingEntity.hurtTime field name/access in
        // 1.21.1. Approximation only: covers the hurt flash, not the
        // full hurt window; render skipping a recently-hurt far entity
        // after the flash is the documented client-side limit.
        if (entity instanceof LivingEntity living && living.hurtTime > 0) {
            return nowTick;
        }
        return Long.MIN_VALUE;
    }
}
