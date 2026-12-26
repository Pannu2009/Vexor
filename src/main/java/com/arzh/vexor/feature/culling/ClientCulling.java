package com.arzh.vexor.feature.culling;

import com.arzh.vexor.config.VexorConfig;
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
    private static final int MAX_OCCLUSION_CHECKS_PER_FRAME = 48;
    private static final long RECHECK_TICKS = 4;

    private record Cached(boolean hidden, long tick, double camX, double camY, double camZ,
                          double entX, double entY, double entZ) {}

    private static final Map<Integer, Cached> occlusionCache = new HashMap<>();
    private static final Map<Integer, Boolean> entityDistanceState = new HashMap<>();
    private static final Map<Long, Boolean> blockEntityDistanceState = new HashMap<>();
    private static long frameWindowStartNanos;
    private static int checksThisFrame;
    private static boolean errorLogged;
    private static java.lang.ref.WeakReference<Level> lastLevelRef;

    private ClientCulling() {}

    public static boolean shouldHideEntity(Entity entity) {
        try {
            if (entity == null || isExempt(entity)) return false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return false;
            if (lastLevelRef == null || lastLevelRef.get() != mc.level) { lastLevelRef = new java.lang.ref.WeakReference<>(mc.level); occlusionCache.clear(); entityDistanceState.clear(); blockEntityDistanceState.clear(); }
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double dx = entity.getX() - cam.x, dy = entity.getY() - cam.y, dz = entity.getZ() - cam.z;
            double distSq = dx * dx + dy * dy + dz * dz;

            // Distance culling (render only).
            if (VexorConfig.moduleAllowed("distance-culling")
                    && VexorConfig.entityDrawDistance > 0
                    && !whitelisted(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) {
                boolean was = entityDistanceState.getOrDefault(entity.getId(), false);
                boolean now = DistanceLogic.hidden(was, distSq, VexorConfig.entityDrawDistance);
                if (now != was) {
                    if (entityDistanceState.size() > 8192) entityDistanceState.clear();
                    entityDistanceState.put(entity.getId(), now);
                }
                if (now) return true;
            }

            // Painting / item-frame back culling.
            if (VexorConfig.moduleAllowed("extra-culling") && VexorConfig.hideBacks
                    && (entity instanceof Painting || entity instanceof ItemFrame)) {
                net.minecraft.core.Direction facing = ((HangingEntity) entity).getDirection();
                if (DistanceLogic.facingAway(cam.x, cam.y, cam.z,
                        entity.getX(), entity.getY(), entity.getZ(),
                        facing.getStepX(), facing.getStepY(), facing.getStepZ())) {
                    return true;
                }
            }

            // Occlusion culling.
            if (VexorConfig.moduleAllowed("entity-occlusion") && VexorConfig.hideBehindWalls
                    && distSq > OCCLUSION_MIN_DISTANCE_SQ) {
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
            net.minecraft.resources.ResourceLocation beId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
            if (whitelisted(beId)) return false;
            if (beId != null && (beId.getPath().equals("beacon") || beId.getPath().equals("end_gateway")
                    || beId.getPath().equals("end_portal") || beId.getPath().equals("conduit"))) return false;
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

    /** Players, glowing, named, bosses, projectiles, TNT and vehicles always draw. */
    static boolean isExempt(Entity e) {
        return e instanceof Player
                || e instanceof EnderDragon || e instanceof WitherBoss
                || e instanceof Projectile || e instanceof PrimedTnt
                || e instanceof Boat || e instanceof AbstractMinecart
                || e.isCurrentlyGlowing()
                || e.hasCustomName() || e.isPassenger() || !e.getPassengers().isEmpty()
                || e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal;
    }

    private static boolean whitelisted(net.minecraft.resources.ResourceLocation id) {
        return id != null && VexorConfig.distanceWhitelist.contains(id.toString());
    }

    private static boolean occluded(Level level, Entity entity, Vec3 cam) {
        long tick = level.getGameTime();
        Cached cached = occlusionCache.get(entity.getId());
        if (cached != null) {
            long age = tick - cached.tick();
            boolean moved = distSq(entity.getX(), entity.getY(), entity.getZ(),
                    cached.entX(), cached.entY(), cached.entZ()) > 1.0
                    || distSq(cam.x, cam.y, cam.z, cached.camX(), cached.camY(), cached.camZ()) > 4.0;
            // Staggered recheck: each entity rechecks on its own tick offset.
            if (!moved && age < RECHECK_TICKS + (entity.getId() & 3)) return cached.hidden();
            if (age < 0) { occlusionCache.remove(entity.getId()); return false; }
        }
        if (!budgetAvailable()) {
            return false; // no budget: fail open, never stale-hidden
        }
        AABB box = entity.getBoundingBox();
        double[][] samples = OcclusionLogic.samplesFor(box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ);
        BlockPos.MutableBlockPos probePos = new BlockPos.MutableBlockPos();
        OcclusionLogic.BlockProbe probe = (x, y, z) -> {
            probePos.set(x, y, z);
            if (!level.hasChunkAt(probePos)) return OcclusionLogic.BlockKind.UNKNOWN;
            BlockState state = level.getBlockState(probePos);
            boolean opaqueFullCube = state.isSolidRender(level, probePos)
                    && state.isCollisionShapeFullBlock(level, probePos)
                    && state.getLightBlock(level, probePos) >= 15;
            return opaqueFullCube ? OcclusionLogic.BlockKind.OPAQUE_FULL_CUBE
                    : OcclusionLogic.BlockKind.OPEN;
        };
        boolean hidden = OcclusionLogic.allSamplesBlocked(probe, cam.x, cam.y, cam.z, samples);
        if (occlusionCache.size() > 8192) occlusionCache.clear();
        occlusionCache.put(entity.getId(), new Cached(hidden, tick, cam.x, cam.y, cam.z,
                entity.getX(), entity.getY(), entity.getZ()));
        return hidden;
    }

    private static boolean budgetAvailable() {
        long now = System.nanoTime();
        if (now - frameWindowStartNanos > 8_000_000L) {
            frameWindowStartNanos = now;
            checksThisFrame = 0;
        }
        return ++checksThisFrame <= MAX_OCCLUSION_CHECKS_PER_FRAME;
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
