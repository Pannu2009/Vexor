package com.arzh.vexor.tick.mc;

import com.arzh.vexor.tick.EntityFacts;
import com.arzh.vexor.tick.EntitySkipGate;
import com.arzh.vexor.tick.SkipGateSettings;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
// VERIFY L10-11: RenderLivingEvent.Pre class/package/generics in
// NeoForge 21.1.x, that it is cancellable, and that cancelling skips
// only the model render (not nameplate/shadow bookkeeping that other
// code expects). Not verified against jars in this lane.

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lane 10 client-side distant-entity render wiring. Client-only class:
 * it references client event/Minecraft types, so it must only ever be
 * loaded and registered from the client entrypoint, never from common
 * code a dedicated server loads.
 *
 * <p>Default OFF, independent switch
 * ({@code throttle.skip_distant_entity_render}): enabling tick
 * throttling does not enable render skipping or vice versa. Handler
 * returns before touching the entity while disabled.
 *
 * <p>Scope limit, stated plainly: this event covers living entities.
 * Boats, minecarts, items, projectiles and other non-living renders
 * are not vetoed here (most are adapter-exempt anyway). Player render
 * goes through its own event path in some versions; players are
 * exempt in the facts either way, so both shapes are safe.
 *
 * <p>Fail-open: any exception leaves the render running, counted and
 * logged once; a tripped decider latches to draw-everything until
 * {@link #reconfigure}.
 */
public final class EntityRenderWiring {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");

    private volatile EntitySkipGate gate =
            EntitySkipGate.disabled(EntitySkipGate.Mode.RENDER);
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    /** Register on the game event bus from the client entrypoint only. */
    public void register(IEventBus gameBus) {
        // VERIFY L10-12: addListener accepts a RenderLivingEvent.Pre
        // handler with wildcard generics and matches subclasses.
        gameBus.addListener(this::onRenderLivingPre);
    }

    /** Apply the opt-in switch; rebuilds the gate, counters reset. */
    public void reconfigure(boolean skipDistantEntityRender) {
        gate = SkipGateSettings.renderGate(skipDistantEntityRender);
        failureLogged.set(false);
        LOGGER.info("VEXOR distant entity render skip {} (opt-in)",
                skipDistantEntityRender ? "ON" : "off");
    }

    public EntitySkipGate gate() {
        return gate;
    }

    private void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        EntitySkipGate current = gate;
        if (!current.enabled()) {
            return;
        }
        try {
            LivingEntity entity = event.getEntity();
            if (entity == null || entity.level() == null) {
                return;
            }
            long nowTick = entity.level().getGameTime();
            EntityFacts facts = EntityFactsAdapter.facts(entity,
                    cameraDistanceSquared(entity),
                    EntityFactsAdapter.clientLastHurtTick(entity, nowTick));
            boolean exempt = EntityFactsAdapter.exemptions(entity)
                    .anyExempt();
            if (!current.shouldRender(facts, exempt, nowTick)) {
                event.setCanceled(true);
            }
            if (current.tripped()
                    && failureLogged.compareAndSet(false, true)) {
                LOGGER.warn("VEXOR entity render decider tripped, "
                        + "drawing everything until reconfigure: {}",
                        current.snapshot().describe());
            }
        } catch (Throwable failure) {
            current.recordHandlerFailure();
            if (failureLogged.compareAndSet(false, true)) {
                LOGGER.warn("VEXOR entity render wiring failed, "
                        + "renders run: {}",
                        current.snapshot().describe(), failure);
            }
        }
    }

    /**
     * Squared distance from the camera entity (falls back to the local
     * player), NaN when neither exists so the coordinator fails open.
     */
    private static double cameraDistanceSquared(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return Double.NaN;
        }
        // VERIFY L10-13: Minecraft.getCameraEntity() and .player field
        // names/access in 1.21.1 mappings.
        Entity viewer = minecraft.getCameraEntity();
        if (viewer == null) {
            viewer = minecraft.player;
        }
        if (viewer == null) {
            return Double.NaN;
        }
        return viewer.distanceToSqr(entity);
    }
}
