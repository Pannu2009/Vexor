package com.arzh.vexor.client.render.host.mc;

import com.arzh.vexor.client.render.extras.ClientExtrasSettings;
import com.arzh.vexor.client.render.extras.EntityExemption;
import com.arzh.vexor.client.render.extras.ExtrasCoordinator;
import com.arzh.vexor.client.render.extras.ToastQueuePolicy;
import com.arzh.vexor.culling.BoundsBox;
import com.arzh.vexor.culling.EntityProbe;
import com.arzh.vexor.culling.MultiPointSightSampler;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

/**
 * NeoForge render-event wiring for the extras policies. COMPILE-UNVERIFIED:
 * no Minecraft/NeoForge jars exist in this environment, so every platform
 * signature below carries a numbered VERIFY mark (L14-nn, listed in
 * lanes/lane14/README.md) to resolve against the pinned 1.21.1 / 21.1.x
 * jars before first compile. Runtime NOT_RUN.
 *
 * <p>What events can and cannot do, honestly:
 * <ul>
 *   <li>Living entities and players: cancellable pre-render events exist,
 *       so occlusion/distance advice is genuinely wired here.</li>
 *   <li>Non-living entities (items, projectiles, ...) and block entities:
 *       no general pre-render event is known; they are NOT culled by this
 *       file. That needs a mixin/LevelRenderer hook in a later lane.</li>
 *   <li>Particles, toasts, weather density: no cancellable admission event
 *       is known. The {@code admitParticleSpawn}/{@code admitToast}/
 *       {@code weatherCount} seams below are ready for a mixin lane to call;
 *       vanilla does not call them today, so those policies change nothing
 *       in game until that lane lands.</li>
 * </ul>
 *
 * <p>Fail-open: any exception in a handler leaves the event uncancelled
 * (entity draws) and logs once. Advice is only ever "skip this draw";
 * ticking, AI, and entity state are never touched.
 */
public final class ExtrasRenderHooks {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");

    private final ExtrasCoordinator coordinator;
    private long frame;
    private boolean errorLogged;

    public ExtrasRenderHooks(ClientExtrasSettings settings) {
        Objects.requireNonNull(settings, "settings");
        this.coordinator = new ExtrasCoordinator(settings,
                new MultiPointSightSampler(this::rayBlocked),
                message -> LOGGER.warn(message));
    }

    public ExtrasCoordinator coordinator() {
        return coordinator;
    }

    /** Call once from the client entrypoint constructor. */
    public void register() {
        // VERIFY L14-01: NeoForge.EVENT_BUS.addListener(methodRef) type
        // inference for each event type (same shape VexorClientEntry uses).
        NeoForge.EVENT_BUS.addListener(this::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(this::onRenderLivingPre);
        NeoForge.EVENT_BUS.addListener(this::onRenderPlayerPre);
        NeoForge.EVENT_BUS.addListener(this::onLoggingOut);
    }

    /** Call after settings are edited/applied in the screen. */
    public void refreshSettings() {
        coordinator.refresh();
    }

    // ------------------------------------------------------------ events

    private void onRenderLevelStage(RenderLevelStageEvent event) {
        // VERIFY L14-02: RenderLevelStageEvent.getStage() and the
        // Stage.AFTER_SKY constant; it must fire once per frame before
        // entities render, so the probe budget/TTL frame is stable.
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            frame++;
        }
    }

    private void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        try {
            // VERIFY L14-03: RenderLivingEvent.Pre is cancellable and
            // getEntity() returns the LivingEntity about to render.
            if (!shouldDraw(event.getEntity())) {
                // VERIFY L14-04: ICancellableEvent.setCanceled(boolean).
                event.setCanceled(true);
            }
        } catch (Throwable t) {
            logOnce("entity culling advice failed, drawing everything", t);
        }
    }

    private void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        try {
            // VERIFY L14-05: RenderPlayerEvent.Pre.getEntity() returns the
            // player (AbstractClientPlayer); if it is getPlayer(), swap.
            // The local player is exempt in shouldDraw, so first-person
            // and third-person self-render are never cancelled.
            if (!shouldDraw(event.getEntity())) {
                event.setCanceled(true);
            }
        } catch (Throwable t) {
            logOnce("player culling advice failed, drawing everything", t);
        }
    }

    private void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        // VERIFY L14-06: ClientPlayerNetworkEvent.LoggingOut exists in
        // 21.1.x (fallback: clear on level unload).
        coordinator.clear();
    }

    // ------------------------------------------------------------- advice

    private boolean shouldDraw(Entity entity) {
        if (entity == null) {
            return true;
        }
        Minecraft minecraft = Minecraft.getInstance(); // VERIFY L14-07
        if (minecraft == null || minecraft.level == null) {
            return true;
        }
        // VERIFY L14-08: gameRenderer.getMainCamera().getPosition() -> Vec3
        // with public x/y/z fields, in world block coordinates.
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        // VERIFY L14-09: Entity.getBoundingBox() -> AABB with public
        // minX/minY/minZ/maxX/maxY/maxZ fields; Entity.getId() -> int.
        AABB box = entity.getBoundingBox();
        BoundsBox bounds = new BoundsBox(box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ);
        boolean exempt = EntityExemption.isExempt(new EntityExemption.Flags(
                entity == minecraft.player,              // VERIFY L14-10: Minecraft.player field
                entity.isCurrentlyGlowing(),             // VERIFY L14-11
                entity.hasCustomName() && entity.isCustomNameVisible(), // VERIFY L14-12
                entity.getVehicle() != null || entity.isPassenger()
                        || !entity.getPassengers().isEmpty(),           // VERIFY L14-13
                entity.isInvisible(),                    // VERIFY L14-14
                false)); // boss/marker link: no generic client API known; see README
        return coordinator.shouldDrawEntity(
                new EntityProbe(entity.getId(), bounds, exempt),
                camera.x, camera.y, camera.z, frame);
    }

    /**
     * One camera-to-point ray against block geometry. Blocked only by a
     * hit on a block that can occlude: glass/leaves-style hits report
     * clear (fail-open), at the cost of missing opaque geometry behind
     * them. Fluids never block sight.
     */
    private boolean rayBlocked(double camX, double camY, double camZ,
                               double x, double y, double z) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft != null ? minecraft.level : null;
        if (level == null) {
            return false;
        }
        // VERIFY L14-15: ClipContext(Vec3, Vec3, Block.COLLIDER, Fluid.NONE,
        // CollisionContext) constructor and enum constants; level.clip(ctx)
        // returns BlockHitResult. CollisionContext.empty() is the no-entity
        // context; if the shape test needs an entity, pass the camera entity.
        BlockHitResult hit = level.clip(new ClipContext(
                new Vec3(camX, camY, camZ), new Vec3(x, y, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        // VERIFY L14-16: HitResult.getType() / Type.MISS, getBlockPos().
        if (hit.getType() == HitResult.Type.MISS) {
            return false;
        }
        // A hit essentially at the target point is the surface the entity
        // stands against, not a wall in front of it.
        Vec3 hitPos = hit.getLocation(); // VERIFY L14-17
        double dx = hitPos.x - x, dy = hitPos.y - y, dz = hitPos.z - z;
        if (dx * dx + dy * dy + dz * dz < 0.01) {
            return false;
        }
        // VERIFY L14-18: BlockState.canOcclude() exists in 1.21.1 and is
        // false for glass/leaves-like blocks. If it was renamed, the
        // fallback is a solid-render test; do not guess silently.
        return level.getBlockState(hit.getBlockPos()).canOcclude();
    }

    // ------------------------------------------- seams for a mixin lane
    // Vanilla does not call these. They exist so the future hook lane is
    // a one-line call at each site instead of new policy plumbing.

    /** Particle spawn admission. True = let it spawn. */
    public boolean admitParticleSpawn() {
        return coordinator.admitParticle(frame);
    }

    /** Toast admission for a stable key (e.g. title text) + showing count. */
    public ToastQueuePolicy.Admission admitToast(String key, int currentlyShowing) {
        return coordinator.admitToast(key, currentlyShowing, System.currentTimeMillis());
    }

    /** Weather units to draw for the vanilla-computed count. */
    public int weatherCount(int vanillaCount) {
        return coordinator.weatherCount(vanillaCount);
    }

    private void logOnce(String message, Throwable cause) {
        if (!errorLogged) {
            errorLogged = true;
            LOGGER.warn("VEXOR " + message, cause);
        }
    }
}
