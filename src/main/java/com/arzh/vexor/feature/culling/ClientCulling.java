package com.arzh.vexor.feature.culling;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.feature.immersive.Decision;
import com.arzh.vexor.feature.immersive.ImmersiveConfig;
import com.arzh.vexor.feature.immersive.ImmersivePolicy;
import com.arzh.vexor.feature.immersive.RenderTier;
import com.arzh.vexor.feature.immersive.Subject;
import com.arzh.vexor.feature.immersive.SubjectKind;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Client-only render decisions: entity occlusion, distance culling and
 * painting/item-frame back culling. Render thread only. Every path fails
 * open: any doubt or exception means the object renders normally. Nothing
 * here touches ticking, AI, or world state.
 */
public final class ClientCulling {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double OCCLUSION_MIN_DISTANCE_SQ = 64.0; // within 8 blocks: always draw
    /** Occlusion never probes beyond this range, even with distance culling off. */
    private static final double OCCLUSION_MAX_DISTANCE_SQ = 128.0 * 128.0;
    /**
     * Occlusion check budget is per 8 ms WINDOW, not per frame: a 16.7 ms
     * frame can span two or three windows and admit that many windows'
     * worth of checks. Named and documented as such; the voxel-probe
     * budget below bounds total block probes per window as well.
     */
    static final int MAX_OCCLUSION_CHECKS_PER_8MS_WINDOW = 48;
    static final long OCCLUSION_WINDOW_NANOS = 8_000_000L;
    /** Hard cap on block probes (all rays, all checks) per 8 ms window. */
    static final int MAX_OCCLUSION_VOXEL_PROBES_PER_8MS_WINDOW = 8192;
    private static final long RECHECK_TICKS = 4;
    /** Rotating-priority probe budget: no entity starves forever. */
    private static final OcclusionBudget BUDGET =
            new OcclusionBudget(MAX_OCCLUSION_CHECKS_PER_8MS_WINDOW, OCCLUSION_WINDOW_NANOS);
    private static final int[] voxelBudget = {MAX_OCCLUSION_VOXEL_PROBES_PER_8MS_WINDOW};
    private static long voxelBudgetWindow = -1L;
    /** Reusable sample buffer + probe: no per-check allocation. */
    private static final double[] SAMPLE_BUFFER =
            new double[OcclusionLogic.SAMPLE_COUNT * 3];
    private static final BlockPos.MutableBlockPos PROBE_POS = new BlockPos.MutableBlockPos();
    // No static Level reference: the probe is built per occluded() call
    // and captures the level locally, so a discarded world/dimension is
    // never retained by a strong static field (rc5 leak).

    private record Cached(boolean hidden, long tick, double camX, double camY, double camZ,
                          double entX, double entY, double entZ) {}

    private static final Map<Integer, Cached> occlusionCache = new HashMap<>();
    private static final Map<Integer, Boolean> entityDistanceState = new HashMap<>();
    private static final Map<Long, Boolean> blockEntityDistanceState = new HashMap<>();
    private static final Map<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.resources.ResourceLocation> BE_ID_CACHE = new HashMap<>();
    private static boolean errorLogged;
    /** Section 23 policy, balanced preset; the config toggle is the gate. */
    private static final ImmersivePolicy IMMERSIVE_POLICY =
            new ImmersivePolicy(ImmersiveConfig.defaults().withEnabled(true));
    private static java.lang.ref.WeakReference<Level> lastLevelRef;

    private ClientCulling() {}

    public static boolean shouldHideEntity(Entity entity) {
        try {
            if (entity == null) return false;
            // Gate first: when every culling feature is config-off, gated
            // or safe-mode disabled, pay nothing — no exemption chain, no
            // Minecraft/camera fetch, no registry lookup, no maths.
            boolean distanceOn = VexorConfig.moduleAllowed("distance-culling")
                    && VexorConfig.entityDrawDistance > 0;
            boolean backsOn = VexorConfig.moduleAllowed("extra-culling")
                    && VexorConfig.hideBacks
                    && (entity instanceof Painting || entity instanceof ItemFrame);
            boolean occlusionOn = VexorConfig.moduleAllowed("entity-occlusion")
                    && VexorConfig.hideBehindWalls;
            boolean immersiveOn = VexorConfig.moduleAllowed("immersive-render")
                    && VexorConfig.immersiveRenderScaling;
            if (!distanceOn && !backsOn && !occlusionOn && !immersiveOn) return false;
            if (isExempt(entity)) return false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return false;
            if (lastLevelRef == null || lastLevelRef.get() != mc.level) { lastLevelRef = new java.lang.ref.WeakReference<>(mc.level); occlusionCache.clear(); entityDistanceState.clear(); blockEntityDistanceState.clear(); }
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double dx = entity.getX() - cam.x, dy = entity.getY() - cam.y, dz = entity.getZ() - cam.z;
            double distSq = dx * dx + dy * dy + dz * dz;

            // Distance culling (render only). The registry reverse lookup
            // only happens when the whitelist is non-empty.
            if (distanceOn
                    && (VexorConfig.distanceWhitelistIds.isEmpty()
                            || !whitelisted(BuiltInRegistries.ENTITY_TYPE
                                    .getKey(entity.getType())))) {
                boolean was = entityDistanceState.getOrDefault(entity.getId(), false);
                boolean now = DistanceLogic.hidden(was, distSq, VexorConfig.entityDrawDistance);
                if (now != was) {
                    if (entityDistanceState.size() > 8192) entityDistanceState.clear();
                    entityDistanceState.put(entity.getId(), now);
                }
                if (now) return true;
            }

            // Painting / item-frame back culling.
            if (backsOn) {
                net.minecraft.core.Direction facing = ((HangingEntity) entity).getDirection();
                if (DistanceLogic.facingAway(cam.x, cam.y, cam.z,
                        entity.getX(), entity.getY(), entity.getZ(),
                        facing.getStepX(), facing.getStepY(), facing.getStepZ())) {
                    return true;
                }
            }

            // Immersive render scaling (section 23, Phase A render-only,
            // opt-in default OFF, never set by presets): far passive
            // animals only, drawn on fewer frames. Ticking is untouched.
            // Babies, targeted or recently hurt animals are exempt;
            // isExempt above already covers named/leashed/ridden/glowing.
            if (immersiveOn
                    && entity instanceof net.minecraft.world.entity.animal.Animal animal
                    && !animal.isBaby()) {
                boolean recentlyActive = animal.hurtTime > 0
                        || animal.getTarget() != null;
                Decision decision = IMMERSIVE_POLICY.evaluate(new Subject(
                        entity.getId(), SubjectKind.SCALABLE_ENTITY, distSq,
                        false, false, recentlyActive, true),
                        mc.level.getGameTime());
                if (decision.renderTier() != RenderTier.FULL
                        && !decision.tickThisTick()) {
                    return true;
                }
            }

            // Occlusion culling, bounded range regardless of distance settings.
            if (occlusionOn && distSq > OCCLUSION_MIN_DISTANCE_SQ
                    && distSq <= OCCLUSION_MAX_DISTANCE_SQ) {
                return occluded(mc.level, entity, cam);
            }
            return false;
        } catch (RuntimeException | LinkageError e) {
            logOnce(e);
            return false; // fail open
        }
    }

    public static boolean shouldHideBlockEntity(BlockEntity be) {
        try {
            if (be == null || !VexorConfig.moduleAllowed("distance-culling")
                    || VexorConfig.blockEntityDrawDistance <= 0) return false;
            // R3-07: registry reverse lookup cached per BE type instead
            // of every block entity every frame.
            net.minecraft.resources.ResourceLocation beId =
                    BE_ID_CACHE.computeIfAbsent(be.getType(),
                            type -> BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type));
            if (!VexorConfig.distanceWhitelistIds.isEmpty() && whitelisted(beId)) return false;
            if (beId != null && isExemptBlockEntity(beId.getPath())) return false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return false;
            if (lastLevelRef == null || lastLevelRef.get() != mc.level) { lastLevelRef = new java.lang.ref.WeakReference<>(mc.level); occlusionCache.clear(); entityDistanceState.clear(); blockEntityDistanceState.clear(); }
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            BlockPos pos = be.getBlockPos();
            double dx = pos.getX() + 0.5 - cam.x, dy = pos.getY() + 0.5 - cam.y, dz = pos.getZ() + 0.5 - cam.z;
            long key = pos.asLong();
            boolean was = blockEntityDistanceState.getOrDefault(key, false);
            boolean now = DistanceLogic.hidden(was, dx * dx + dy * dy + dz * dz,
                    VexorConfig.blockEntityDrawDistance);
            if (now != was) {
                if (blockEntityDistanceState.size() > 8192) blockEntityDistanceState.clear();
                blockEntityDistanceState.put(key, now);
            }
            return now;
        } catch (RuntimeException | LinkageError e) {
            logOnce(e);
            return false;
        }
    }

    /**
     * Always draw: players, bosses/end crystals, projectiles, primed TNT,
     * vehicles and anything ridden/riding/controlling, leashed mobs,
     * glowing or named entities, and short-lived/decorative entities whose
     * disappearance would be obvious or confusing (items, XP orbs, falling
     * blocks, area clouds, lightning, displays, markers, interactions).
     */
    static boolean isExempt(Entity e) {
        return e instanceof Player
                || e instanceof EnderDragon || e instanceof WitherBoss
                || e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal
                || e instanceof Projectile || e instanceof PrimedTnt
                || e instanceof Boat || e instanceof AbstractMinecart
                || e instanceof net.minecraft.world.entity.item.ItemEntity
                || e instanceof net.minecraft.world.entity.ExperienceOrb
                || e instanceof net.minecraft.world.entity.item.FallingBlockEntity
                || e instanceof net.minecraft.world.entity.AreaEffectCloud
                || e instanceof net.minecraft.world.entity.LightningBolt
                || e instanceof net.minecraft.world.entity.Display
                || e instanceof net.minecraft.world.entity.Marker
                || e instanceof net.minecraft.world.entity.Interaction
                || e.isCurrentlyGlowing()
                || e.hasCustomName() || e.isCustomNameVisible()
                || e.isPassenger() || !e.getPassengers().isEmpty()
                || e.isVehicle() || e.getControllingPassenger() != null
                || (e instanceof net.minecraft.world.entity.Mob mob && mob.isLeashed());
    }

    /** Block entities that always draw: beacons, portals/gateways, conduits, spawners. */
    static boolean isExemptBlockEntity(String path) {
        return switch (path) {
            case "beacon", "end_gateway", "end_portal", "conduit", "spawner" -> true;
            default -> false;
        };
    }

    private static boolean whitelisted(net.minecraft.resources.ResourceLocation id) {
        // Parsed-id set: no id.toString() allocation on the hot path.
        return id != null && VexorConfig.distanceWhitelistIds.contains(id);
    }

    private static boolean occluded(Level level, Entity entity, Vec3 cam) {
        long tick = level.getGameTime();
        Cached cached = occlusionCache.get(entity.getId());
        if (cached != null) {
            long age = tick - cached.tick();
            boolean moved = distSq(entity.getX(), entity.getY(), entity.getZ(),
                    cached.entX(), cached.entY(), cached.entZ()) > 1.0
                    || distSq(cam.x, cam.y, cam.z, cached.camX(), cached.camY(), cached.camZ()) > 4.0;
            // Game time went backwards (/time set): never serve stale-hidden.
            if (age < 0) { occlusionCache.remove(entity.getId()); return false; }
            // Staggered recheck: each entity rechecks on its own tick offset.
            if (!moved && age < RECHECK_TICKS + (entity.getId() & 3)) return cached.hidden();
        }
        if (!BUDGET.tryAcquire(entity.getId(), System.nanoTime())) {
            return false; // no budget: fail open, never stale-hidden
        }
        if (BUDGET.windowIndex() != voxelBudgetWindow) {
            voxelBudgetWindow = BUDGET.windowIndex();
            voxelBudget[0] = MAX_OCCLUSION_VOXEL_PROBES_PER_8MS_WINDOW;
        }
        if (voxelBudget[0] <= 0) return false; // probe budget spent: fail open
        AABB box = entity.getBoundingBox();
        int sampleCount = OcclusionLogic.fillSamples(SAMPLE_BUFFER,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        OcclusionLogic.BlockProbe probe = (x, y, z) -> {
            PROBE_POS.set(x, y, z);
            if (!level.hasChunkAt(PROBE_POS)) return OcclusionLogic.BlockKind.UNKNOWN;
            BlockState state = level.getBlockState(PROBE_POS);
            boolean opaqueFullCube = state.isSolidRender(level, PROBE_POS)
                    && state.isCollisionShapeFullBlock(level, PROBE_POS)
                    && state.getLightBlock(level, PROBE_POS) >= 15;
            return opaqueFullCube ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE
                    : OcclusionLogic.BlockKind.OPEN;
        };
        boolean hidden = OcclusionLogic.allSamplesBlockedFlatBudgeted(
                probe, cam.x, cam.y, cam.z, SAMPLE_BUFFER, sampleCount, voxelBudget);
        if (occlusionCache.size() > 8192) occlusionCache.clear();
        occlusionCache.put(entity.getId(), new Cached(hidden, tick, cam.x, cam.y, cam.z,
                entity.getX(), entity.getY(), entity.getZ()));
        return hidden;
    }

    private static double distSq(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }

    private static void logOnce(Throwable e) {
        if (!errorLogged) {
            errorLogged = true;
            LOGGER.warn("VEXOR culling hit an error and failed open (rendering normally)", e);
        }
    }
}
