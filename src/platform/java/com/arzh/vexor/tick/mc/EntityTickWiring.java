package com.arzh.vexor.tick.mc;

import com.arzh.vexor.tick.EntityFacts;
import com.arzh.vexor.tick.EntitySkipGate;
import com.arzh.vexor.tick.HurtTracker;
import com.arzh.vexor.tick.SkipGateSettings;
import com.arzh.vexor.tick.SkipSettings;

import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
// VERIFY L10-08: event class names/packages in NeoForge 21.1.x —
// EntityTickEvent.Pre (cancellable), LivingDamageEvent.Post,
// EntityLeaveLevelEvent, LevelEvent.Unload. None verified against
// jars in this lane; no Minecraft/NeoForge jars exist in the tree.

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lane 10 server-side entity-tick wiring. Common code: no client
 * types, so the same class can register from a client entrypoint
 * (single-player integrated server only) or a future common/server
 * entrypoint (dedicated server). Until that entrypoint decision is
 * made, a dedicated server simply does not have this mod and nothing
 * is throttled there — stated plainly in the lane report.
 *
 * <p>Default OFF: the gate starts disabled and the handler returns
 * before touching the entity. Turning it on is the explicit
 * {@code throttle.entity_ticks} config act via {@link #reconfigure};
 * presets never reach this class.
 *
 * <p>Fail-open at every layer: client-side entities are never
 * cancelled (that would desync from the server), any handler exception
 * leaves the tick running and is counted + logged once, and a tripped
 * decider latches to run-everything until reconfigure/level-unload.
 */
public final class EntityTickWiring {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");

    private volatile EntitySkipGate gate =
            EntitySkipGate.disabled(EntitySkipGate.Mode.TICK);
    private final HurtTracker hurtTracker =
            new HurtTracker(SkipSettings.DEFAULT_HURT_WINDOW_TICKS);
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    /** Register on the game event bus (NeoForge.EVENT_BUS). */
    public void register(IEventBus gameBus) {
        // VERIFY L10-09: IEventBus.addListener method-reference
        // overload infers each event type, and EntityTickEvent.Pre is
        // posted on the game bus for every entity tick both sides.
        gameBus.addListener(this::onEntityTickPre);
        gameBus.addListener(this::onLivingDamagePost);
        gameBus.addListener(this::onEntityLeaveLevel);
        gameBus.addListener(this::onLevelUnload);
    }

    /**
     * Apply the opt-in switch. Rebuilds the gate (counters reset,
     * tripped latch cleared) and forgets hurt history.
     */
    public void reconfigure(boolean throttleEntityTicks) {
        gate = SkipGateSettings.tickGate(throttleEntityTicks);
        hurtTracker.clear();
        failureLogged.set(false);
        LOGGER.info("VEXOR entity tick throttle {} (gameplay-changing, "
                + "opt-in)", throttleEntityTicks ? "ON" : "off");
    }

    public EntitySkipGate gate() {
        return gate;
    }

    private void onEntityTickPre(EntityTickEvent.Pre event) {
        EntitySkipGate current = gate;
        if (!current.enabled()) {
            return;
        }
        try {
            Entity entity = event.getEntity();
            if (entity == null || entity.level() == null
                    || entity.level().isClientSide()) {
                return;
            }
            long nowTick = entity.level().getGameTime();
            EntityFacts facts = EntityFactsAdapter.facts(entity,
                    EntityFactsAdapter.nearestPlayerDistanceSquared(entity),
                    hurtTracker.lastHurtTick(entity.getId(), nowTick));
            boolean exempt = EntityFactsAdapter.exemptions(entity)
                    .anyExempt();
            if (!current.shouldTick(facts, exempt, nowTick)) {
                // VERIFY L10-10: cancelling EntityTickEvent.Pre skips
                // exactly this entity's tick (passengers, tickCount,
                // despawn checks) and nothing else; confirm no
                // required bookkeeping is bypassed in 21.1.x.
                event.setCanceled(true);
            }
            logTripOnce(current);
        } catch (Throwable failure) {
            current.recordHandlerFailure();
            logFailureOnce("entity tick wiring failed, ticks run", failure);
        }
    }

    private void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!gate.enabled()) {
            return;
        }
        try {
            Entity entity = event.getEntity();
            if (entity != null && entity.level() != null
                    && !entity.level().isClientSide()) {
                hurtTracker.record(entity.getId(),
                        entity.level().getGameTime());
            }
        } catch (Throwable failure) {
            gate.recordHandlerFailure();
            logFailureOnce("hurt tracking failed, ticks run", failure);
        }
    }

    private void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        try {
            Entity entity = event.getEntity();
            if (entity != null) {
                hurtTracker.forget(entity.getId());
            }
        } catch (Throwable ignored) {
            // Cleanup only; a stale entry expires by window anyway.
        }
    }

    private void onLevelUnload(LevelEvent.Unload event) {
        hurtTracker.clear();
        gate.resetAfterFailure();
        failureLogged.set(false);
    }

    private void logTripOnce(EntitySkipGate current) {
        if (current.tripped()) {
            logFailureOnce("entity tick decider tripped, running "
                    + "everything until reconfigure", null);
        }
    }

    private void logFailureOnce(String message, Throwable failure) {
        if (failureLogged.compareAndSet(false, true)) {
            if (failure != null) {
                LOGGER.warn("VEXOR {}: {}", message, currentSnapshot(),
                        failure);
            } else {
                LOGGER.warn("VEXOR {}: {}", message, currentSnapshot());
            }
        }
    }

    private String currentSnapshot() {
        return gate.snapshot().describe();
    }
}
