package com.arzh.vexor.logic.mc;

import com.arzh.vexor.logic.MobGoalDecision;
import com.arzh.vexor.logic.MobGoalFacts;
import com.arzh.vexor.logic.MobGoalGate;
import com.arzh.vexor.logic.MobGoalSettings;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Lane 12 platform sketch: mob AI-step throttling via NeoForge events.
 *
 * <p><b>COMPILE-UNVERIFIED, runtime NOT_RUN.</b> Nothing here has been
 * compiled against Minecraft/NeoForge 1.21.1 jars or booted in game.
 * Every uncertain API carries a numbered {@code // VERIFY L12-nn}
 * comment; the list is in lanes/lane12/REPORT.md. Do not register this
 * adapter until those are resolved against real artifacts and the
 * side/entrypoint decision in the report is made (the current VEXOR
 * entry is client-only; goal AI runs on the logical server).
 *
 * <p>Mechanism, honestly: NeoForge has no goal-selector tick event.
 * {@code EntityTickEvent.Pre} fires before the whole entity tick and
 * cancelling it would skip physics, effects, timers and despawn too,
 * so this adapter never cancels it. Instead, on a
 * {@link MobGoalDecision#HOLD_AI_STEP} decision it sets the mob's
 * NoAi flag for that tick and restores it on the next run decision.
 * That holds the whole AI step (goal scan, running goals, target
 * selector, navigation, controls), which is why the pure gate's
 * exemption list is wide and the feature is opt-in, default OFF.
 *
 * <p>Fail-open rules enforced here:
 * <ul>
 *   <li>opt-in off (default): listener returns immediately, no facts
 *       are built, no mob is touched; any mobs still held from a
 *       previous enabled period are restored first;</li>
 *   <li>a mob whose NoAi was set by something else is never touched
 *       and never "restored" to AI-on;</li>
 *   <li>before holding, a persistent-data marker is written, so a
 *       crash/reload while held is recoverable on join (the marker
 *       distinguishes our hold from a deliberate NoAi);</li>
 *   <li>held mobs are restored on run decision, on leaving the level
 *       (before save), on server stopping, and on any exception;</li>
 *   <li>any exception trips the adapter: restore everything, log
 *       once, stay off until explicitly reset. Vanilla AI continues.</li>
 * </ul>
 *
 * <p>Known costs, not hidden: the Pre listener runs for every entity
 * every tick (cheap instanceof + opt-in check when off); when on,
 * nearest-player distance is O(players) per mob per tick; toggling
 * NoAi flips synced entity data, so clients/other mods can observe
 * the flicker and each toggle may cost a sync packet. Whether the
 * saved goal-scan work beats these costs is unmeasured.
 */
public final class MobGoalEventAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");
    private static final String HOLD_TAG = "vexorGoalHold";

    /**
     * Brain/activity-driven types exempt in v1. Incomplete by nature:
     * modded brain mobs are not listed, which is one more reason this
     * stays opt-in. VERIFY L12-09: type ids and brain-driven set.
     */
    private static final Set<String> BRAIN_DRIVEN_TYPES = Set.of(
            "minecraft:villager",
            "minecraft:wandering_trader",
            "minecraft:piglin",
            "minecraft:piglin_brute",
            "minecraft:allay",
            "minecraft:frog",
            "minecraft:tadpole",
            "minecraft:warden");

    private final MobGoalGate gate;
    private final BooleanSupplier optIn;
    private final Set<UUID> held = new HashSet<>();
    private boolean wasEnabled;
    private boolean tripped;
    private boolean errorLogged;
    private long restored;
    private long recoveredOnJoin;
    private long errors;

    /**
     * @param settings gate settings; {@code enabled} in settings is
     *                 ignored in favour of {@code optIn} so config
     *                 remains the single opt-in source
     * @param optIn    live config lookup, default must be false and
     *                 presets must never flip it
     */
    public MobGoalEventAdapter(MobGoalSettings settings, BooleanSupplier optIn) {
        this.gate = new MobGoalGate(settings.withEnabled(false));
        this.optIn = optIn;
    }

    /**
     * Register listeners on the NeoForge game bus. Call only from a
     * common (both-sides) entrypoint; see REPORT.md side decision.
     * VERIFY L12-01: NeoForge.EVENT_BUS.addListener overload resolution
     * for each handler signature in 21.1.x.
     */
    public void register() {
        NeoForge.EVENT_BUS.addListener(this::onEntityTickPre);
        NeoForge.EVENT_BUS.addListener(this::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(this::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
    }

    public MobGoalGate.Counters counters() {
        return gate.counters();
    }

    public int heldNow() {
        return held.size();
    }

    public long restored() {
        return restored;
    }

    public long recoveredOnJoin() {
        return recoveredOnJoin;
    }

    public long errors() {
        return errors;
    }

    /** Re-arm after a trip; only on explicit user/config action. */
    public void resetTrip() {
        tripped = false;
        errorLogged = false;
    }

    // VERIFY L12-02: EntityTickEvent.Pre class, getEntity(), firing on
    // both logical sides, and that cancelling is NOT done here.
    private void onEntityTickPre(EntityTickEvent.Pre event) {
        try {
            if (tripped || !optIn.getAsBoolean()) {
                if (wasEnabled) {
                    wasEnabled = false;
                    gate.setEnabled(false);
                    restoreAll(event.getEntity().level());
                }
                // A held mob in another dimension missed restoreAll;
                // restore it directly when it next ticks.
                if (event.getEntity() instanceof Mob mob
                        && held.contains(mob.getUUID())) {
                    restore(mob);
                }
                return;
            }
            if (!wasEnabled) {
                wasEnabled = true;
                gate.setEnabled(true);
            }
            Entity entity = event.getEntity();
            if (!(entity instanceof Mob mob)) {
                return;
            }
            // VERIFY L12-03: Entity.level() accessor name in 1.21.1.
            if (mob.level().isClientSide()) {
                return;
            }
            UUID id = mob.getUUID();
            boolean weHold = held.contains(id);
            // VERIFY L12-04: Mob.isNoAi()/setNoAi(boolean) semantics:
            // AI step skipped while set, flag synced + persisted.
            if (mob.isNoAi() && !weHold) {
                return; // someone else disabled AI: never touch
            }
            MobGoalDecision decision = gate.decide(facts(mob), nowTick(mob));
            if (decision == MobGoalDecision.HOLD_AI_STEP) {
                if (!weHold) {
                    // Marker first: if the server dies after setNoAi,
                    // join recovery can tell our hold from deliberate.
                    // VERIFY L12-05: getPersistentData() CompoundTag API.
                    mob.getPersistentData().putBoolean(HOLD_TAG, true);
                    mob.setNoAi(true);
                    held.add(id);
                }
            } else if (weHold) {
                restore(mob);
            }
        } catch (Throwable failure) {
            trip(failure, event.getEntity());
        }
    }

    private MobGoalFacts facts(Mob mob) {
        double distSq = Double.MAX_VALUE; // no player: far band
        // VERIFY L12-06: Level.players() list and distanceToSqr(Entity).
        for (Player player : mob.level().players()) {
            double d = mob.distanceToSqr(player);
            if (d < distSq) {
                distSq = d;
            }
        }
        long now = nowTick(mob);
        // VERIFY L12-07: hurtTime field semantics; using "hurt right
        // now" is conservative (exempts while hurt animation runs).
        long lastHurt = mob.hurtTime > 0 ? now : Long.MIN_VALUE;
        return new MobGoalFacts(
                keyOf(mob.getUUID()),
                distSq,
                lastHurt,
                mob.getTarget() != null,
                mob.hasCustomName(),
                // VERIFY L12-08: leash accessor (isLeashed/getLeashHolder).
                mob.isLeashed(),
                mob.isPassenger() || !mob.getPassengers().isEmpty(),
                mob instanceof EnderDragon || mob instanceof WitherBoss,
                mob.isPersistenceRequired(),
                isBrainDriven(mob),
                false, // originallyNoAi handled before facts are built
                mob.isInWaterOrBubble() || mob.isInLava() || mob.isOnFire(),
                // VERIFY L12-10: getNavigation().isInProgress().
                mob.getNavigation().isInProgress());
    }

    private boolean isBrainDriven(Mob mob) {
        // VERIFY L12-09: BuiltInRegistries.ENTITY_TYPE.getKey(getType()).
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        return typeId != null && BRAIN_DRIVEN_TYPES.contains(typeId.toString());
    }

    private long nowTick(Mob mob) {
        // VERIFY L12-11: Level.getGameTime() as the decision clock.
        return mob.level().getGameTime();
    }

    private static long keyOf(UUID id) {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }

    // VERIFY L12-12: EntityJoinLevelEvent getEntity()/getLevel().
    private void onEntityJoin(EntityJoinLevelEvent event) {
        try {
            if (event.getLevel().isClientSide()) {
                return;
            }
            if (event.getEntity() instanceof Mob mob
                    && mob.isNoAi()
                    && mob.getPersistentData().getBoolean(HOLD_TAG)) {
                // Crash/reload while held: undo our hold, keep marker
                // semantics exact (deliberate NoAi has no marker).
                mob.setNoAi(false);
                mob.getPersistentData().remove(HOLD_TAG);
                recoveredOnJoin++;
            }
        } catch (Throwable failure) {
            trip(failure, event.getEntity());
        }
    }

    // VERIFY L12-13: EntityLeaveLevelEvent getEntity()/getLevel(), and
    // that restore here happens before the entity is saved.
    private void onEntityLeave(EntityLeaveLevelEvent event) {
        try {
            if (event.getEntity() instanceof Mob mob) {
                if (held.contains(mob.getUUID())) {
                    restore(mob);
                }
                gate.forget(keyOf(mob.getUUID()));
            }
        } catch (Throwable failure) {
            trip(failure, event.getEntity());
        }
    }

    // VERIFY L12-14: ServerStoppingEvent and reaching loaded mobs to
    // restore; restoreAll(level) below only covers one level, so a
    // real implementation must iterate server levels/entities.
    private void onServerStopping(ServerStoppingEvent event) {
        try {
            wasEnabled = false;
            gate.setEnabled(false);
            gate.clear();
            // Held mobs not restored here keep the persistent marker,
            // so join recovery undoes the hold on next load. That is
            // the fail-open backstop, not the primary path.
            held.clear();
        } catch (Throwable failure) {
            trip(failure, null);
        }
    }

    private void restore(Mob mob) {
        held.remove(mob.getUUID());
        mob.setNoAi(false);
        mob.getPersistentData().remove(HOLD_TAG);
        restored++;
    }

    /**
     * Restore held mobs reachable from one level. Mobs in other
     * levels are restored directly when they next tick (disabled path
     * above), on leave, or by join recovery via the marker. A
     * server-wide restore iterating all levels is still the cleaner
     * ship shape (VERIFY L12-14); this sketch does not pretend the
     * one-level sweep is complete.
     */
    private void restoreAll(net.minecraft.world.level.Level level) {
        if (level instanceof ServerLevel serverLevel) {
            // VERIFY L12-15: ServerLevel.getEntities().getAll() shape.
            for (Entity entity : serverLevel.getEntities().getAll()) {
                if (entity instanceof Mob mob && held.contains(mob.getUUID())) {
                    restore(mob);
                }
            }
        }
    }

    private void trip(Throwable failure, Entity context) {
        errors++;
        tripped = true;
        wasEnabled = false;
        gate.setEnabled(false);
        if (!errorLogged) {
            errorLogged = true;
            LOGGER.warn("VEXOR mob goal throttle failed; disabling, "
                    + "vanilla AI continues", failure);
        }
        try {
            if (context != null) {
                restoreAll(context.level());
            }
        } catch (Throwable ignored) {
            // Markers remain; join recovery is the backstop.
        }
    }
}
