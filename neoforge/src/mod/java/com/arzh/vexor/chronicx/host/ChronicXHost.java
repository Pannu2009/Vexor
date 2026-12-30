package com.arzh.vexor.chronicx.host;

import com.arzh.vexor.chronicx.host.core.HostConfig;
import com.arzh.vexor.chronicx.host.core.HostMode;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * NeoForge lifecycle glue for the ChronicX host: owns the
 * {@link HostRuntime} and the per-level {@link ClientLevelWorldProbe},
 * feeds the visible set, and ticks the runtime once per client tick.
 *
 * <p>Observe mode only in this wiring: the config is
 * {@link HostConfig#defaults()} (OBSERVE) and {@code drawSinkReady} is
 * passed as false, so the suppression policy can never cancel a vanilla
 * draw from here. Vanilla/Sodium terrain rendering is untouched; this
 * lane only tracks, snapshots and meshes alongside it and logs a
 * throttled summary line.
 *
 * <p>Integration points for the coordinator (not done here, they live
 * outside this lane):
 * <ul>
 *   <li>Call {@link #init(IEventBus)} from the mod constructor next to
 *       {@code ChronicXInit.init()}.</li>
 *   <li>Call {@link #invalidateBlock(BlockPos)} from whatever block-change
 *       / section-dirty hook the host adopts, and
 *       {@link #disposeChunkColumn(int, int)} on chunk unload, so edits
 *       and unloads reach the registry promptly. Without them the host
 *       still works, it just re-meshes on visible-set refresh only.</li>
 *   <li>Hand {@link #runtime()} an outcome listener from the upload/draw
 *       lane, and only then pass a real draw-sink-ready flag.</li>
 * </ul>
 *
 * <p>Author: ChronicX host wiring lane A, 2026-12-28. Own code, public
 * NeoForge client event API only.
 */
public final class ChronicXHost {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Log one summary line per this many ticks while a level is loaded. */
    private static final int LOG_EVERY_TICKS = 200;

    // No visible-set cap: coverage is measured against the full
    // frustum+distance-culled set (see VisibleSetFeed). Truncating it
    // would let suppression engage over unmeshed on-screen sections.

    private static HostRuntime runtime;
    private static com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge bridge;
    private static ClientLevelWorldProbe probe;
    private static ClientLevel probeLevel;
    private static SectionKey lastCameraSection;
    private static int lastRenderDistance = -1;
    private static int lastLookBucket = Integer.MIN_VALUE;
    private static long tickCount;
    // Last frame's camera-relative MVP + camera position, captured from
    // renderSectionLayer, used to frustum-cull the visible feed.
    private static org.joml.Matrix4f lastMvp;
    private static double lastMvpCamX, lastMvpCamY, lastMvpCamZ;
    private static long lastMvpTick = -1_000_000L;
    // Sections whose vanilla dirty mark was cancelled while suppressing;
    // re-dirtied on the first non-suppressing frame (vanilla fallback).
    private static final java.util.Set<SectionKey> skippedVanillaRebuilds =
            new java.util.LinkedHashSet<>();
    private static boolean wasSuppressing;
    private static boolean redirtying;
    private static long skippedRebuildCount;

    private ChronicXHost() {
    }

    /** Create the runtime and register client lifecycle listeners. */
    public static synchronized void init(IEventBus modBus) {
        if (runtime != null) {
            return;
        }
        // ChronicX is the terrain renderer. Default suppress
        // (ChronicExtra config), vanilla fallback per layer on any failure.
        // Safe mode (Compatibility section) forces off + 1 worker without
        // rewriting stored settings. Precedence: -Dvexor.chronicx.mode
        // (dev override) > safe mode > stored mode.
        com.arzh.vexor.chronicextra.ChronicExtraOptions extra =
                com.arzh.vexor.chronicextra.ChronicExtraOptions.get();
        String modeProp = System.getProperty("vexor.chronicx.mode", extra.effectiveChronicXMode());
        HostMode mode = switch (modeProp.toLowerCase()) {
            case "observe" -> HostMode.OBSERVE;
            case "suppress" -> HostMode.SUPPRESS;
            default -> HostMode.OFF;
        };
        HostConfig cfg = HostConfig.validated(mode, extra.effectiveWorkerThreads(), true,
                extra.chronicx.uploadBudgetMs, 16L*1024*1024,
                extra.chronicx.snapshotBudgetMs, 1024, 0.98, 3, false);
        runtime = new HostRuntime(cfg);
        bridge = new com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge(cfg,
                () -> probe == null ? java.util.Map.of() : probe.spriteKeys());
        com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge.install(bridge);
        runtime.setOutcomeListener(bridge::onOutcome);
        NeoForge.EVENT_BUS.addListener(ChronicXHost::onClientTick);
        NeoForge.EVENT_BUS.addListener(ChronicXHost::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(ChronicXHost::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(ChronicXHost::onChunkUnload);
        NeoForge.EVENT_BUS.addListener(ChronicXHost::onChunkLoad);
        LOGGER.info("[ChronicX] host wiring up, mode={} (vanilla fallback per layer)",
                runtime.mode());
    }

    public static synchronized HostRuntime runtime() {
        return runtime;
    }

    public static synchronized ClientLevelWorldProbe probe() {
        return probe;
    }

    /** Block changed in the client level: invalidate affected sections. */
    public static synchronized void invalidateBlock(BlockPos pos) {
        if (runtime == null || probeLevel == null || redirtying) {
            return;
        }
        CameraViewSnapshot camera = cameraSnapshot();
        runtime.invalidateBlock(pos.getX(), pos.getY(), pos.getZ(),
                camera.x, camera.y, camera.z,
                camera.lookX, camera.lookY, camera.lookZ);
    }

    /** Chunk column unloaded: dispose every tracked section in it. */
    public static synchronized void disposeChunkColumn(int chunkX, int chunkZ) {
        if (runtime == null || probeLevel == null) {
            return;
        }
        for (int sy = probeLevel.getMinSection(); sy < probeLevel.getMaxSection(); sy++) {
            SectionKey key = new SectionKey(chunkX, sy, chunkZ);
            runtime.disposeSection(key);
            skippedVanillaRebuilds.remove(key);
            if (bridge != null) bridge.removeSection(key);
        }
    }

    /** Stop the runtime and drop per-level state (shutdown / tests). */
    public static synchronized void shutdown() {
        if (runtime != null) {
            runtime.close();
            runtime = null;
        }
        probe = null;
        probeLevel = null;
        lastCameraSection = null;
        lastRenderDistance = -1;
        skippedVanillaRebuilds.clear();
        wasSuppressing = false;
        lastMvp = null;
    }

    // -- vanilla rebuild skipping -------------------------------------------

    /** Capture the frame MVP (renderSectionLayer) for the visible feed. */
    public static synchronized void captureFrameMatrices(
            org.joml.Matrix4fc projection, org.joml.Matrix4fc modelView,
            double camX, double camY, double camZ) {
        if (runtime == null || runtime.mode() == HostMode.OFF) return;
        lastMvp = new org.joml.Matrix4f(projection).mul(modelView);
        lastMvpCamX = camX; lastMvpCamY = camY; lastMvpCamZ = camZ;
        lastMvpTick = tickCount;
    }

    private static boolean suppressing() {
        return bridge != null && bridge.suppressing();
    }

    /**
     * True when vanilla may skip rebuilding this section: suppression is
     * engaged this frame and ChronicX has a READY/EMPTY mesh for it.
     * Call BEFORE invalidating the section for the same edit, and pair a
     * true result with {@link #noteSkippedVanillaRebuild}.
     */
    public static synchronized boolean shouldSkipVanillaRebuild(int x, int y, int z) {
        return runtime != null && !redirtying
                && runtime.shouldSkipVanillaRebuild(new SectionKey(x, y, z), suppressing());
    }

    /** Remember a cancelled vanilla dirty mark for fallback re-dirty. */
    public static synchronized void noteSkippedVanillaRebuild(int x, int y, int z) {
        skippedVanillaRebuilds.add(new SectionKey(x, y, z));
        skippedRebuildCount++;
    }

    /** True when the whole vanilla compile pass may be skipped. */
    public static synchronized boolean shouldSkipVanillaCompileAll() {
        return runtime != null && runtime.shouldSkipVanillaCompileAll(suppressing());
    }

    public static synchronized long skippedVanillaRebuildCount() {
        return skippedRebuildCount;
    }

    /**
     * Suppression just ended: every section whose vanilla rebuild was
     * skipped is stale in vanilla, so re-dirty it now. Runs once per
     * suppressing -> fallback transition, not per frame.
     */
    private static void redirtySkippedLocked() {
        if (skippedVanillaRebuilds.isEmpty()) return;
        var sections = new java.util.ArrayList<>(skippedVanillaRebuilds);
        skippedVanillaRebuilds.clear();
        redirtying = true;
        try {
            var renderer = Minecraft.getInstance().levelRenderer;
            for (SectionKey key : sections) {
                renderer.setSectionDirty(key.x(), key.y(), key.z(), false);
            }
            LOGGER.info("[ChronicX] fallback: re-dirtied {} vanilla sections "
                    + "whose rebuild was skipped while suppressing", sections.size());
        } catch (Throwable t) {
            LOGGER.warn("[ChronicX] vanilla re-dirty failed: {}", t.toString());
        } finally {
            redirtying = false;
        }
    }

    // -- events --------------------------------------------------------------

    private static void onClientTick(ClientTickEvent.Post event) {
        synchronized (ChronicXHost.class) {
            tickLocked();
        }
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        synchronized (ChronicXHost.class) {
            if (event.getLevel() == probeLevel) {
                resetLevelLocked();
            }
        }
    }

    private static void onChunkUnload(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        synchronized (ChronicXHost.class) {
            if (event.getLevel() == probeLevel && event.getChunk() != null) {
                disposeChunkColumn(event.getChunk().getPos().x, event.getChunk().getPos().z);
            }
        }
    }

    private static void onChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        synchronized (ChronicXHost.class) {
            if (event.getLevel() == probeLevel) {
                lastCameraSection = null; // visible feed refresh next tick
            }
        }
    }

    /** Renderer hook: evaluate suppression verdict once per frame. */
    public static synchronized void beginDrawFrame() {
        if (bridge != null && runtime != null) {
            bridge.beginFrame(runtime.coverage(), probeLevel != null);
            boolean now = suppressing();
            if (wasSuppressing && !now) {
                redirtySkippedLocked();
            }
            wasSuppressing = now;
        }
    }


    /** Per render frame (LevelRenderer.setupRender): drain/capture + verdict. */
    public static synchronized void onRenderFrame() {
        if (runtime == null || runtime.mode() == HostMode.OFF || probe == null) return;
        CameraViewSnapshot camera = cameraSnapshot();
        runtime.tick(probe, camera.x, camera.y, camera.z,
                camera.lookX, camera.lookY, camera.lookZ,
                bridge != null && bridge.ready(), false);
        beginDrawFrame();
    }

    public static synchronized void invalidateSection(int x, int y, int z) {
        if (runtime == null || probeLevel == null || redirtying) return;
        CameraViewSnapshot camera = cameraSnapshot();
        runtime.invalidateSection(new SectionKey(x, y, z),
                camera.x, camera.y, camera.z, camera.lookX, camera.lookY, camera.lookZ);
    }

    /** Resource/atlas reload: drop meshes, re-mesh from fresh probe. */
    public static synchronized void onAllChanged() {
        if (runtime == null) return;
        runtime.reset();
        if (bridge != null) bridge.onLevelUnload();
        wasSuppressing = false;
        // allChanged's own dirty marks may have been cancelled by the
        // rebuild skip while suppression was engaged; re-dirty those
        // sections now that reset makes the guard pass them through.
        redirtySkippedLocked();
        lastCameraSection = null;
        lastRenderDistance = -1;
        if (probeLevel != null) probe = new ClientLevelWorldProbe(probeLevel);
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        synchronized (ChronicXHost.class) {
            resetLevelLocked();
        }
    }

    private static void resetLevelLocked() {
        if (runtime != null) {
            runtime.reset();
        }
        if (bridge != null) bridge.onLevelUnload();
        com.arzh.vexor.chroniccore.ChronicSuiteInit.onLevelUnload();
        skippedVanillaRebuilds.clear();
        wasSuppressing = false;
        lastMvp = null;
        probe = null;
        probeLevel = null;
        lastCameraSection = null;
        lastRenderDistance = -1;
    }

    private static void tickLocked() {
        if (runtime == null || runtime.mode() == HostMode.OFF) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            if (probeLevel != null) {
                resetLevelLocked();
            }
            return;
        }
        if (level != probeLevel) {
            resetLevelLocked();
            probeLevel = level;
            probe = new ClientLevelWorldProbe(level);
            LOGGER.info("[ChronicX] observing level, sections {}..{}",
                    level.getMinSection(), level.getMaxSection());
        }

        CameraViewSnapshot camera = cameraSnapshot();
        int renderDistance = minecraft.options.renderDistance().get();
        SectionKey cameraSection = HostSectionKeys.ofPoint(camera.x, camera.y, camera.z);
        // Frustum culling makes the visible set look-dependent: refresh
        // on a ~22.5 degree look-bucket change as well as movement.
        int lookBucket = (int) Math.floor(Math.atan2(camera.lookZ, camera.lookX)
                / (Math.PI / 8.0)) * 8
                + (int) Math.floor((camera.lookY + 1.0) * 4.0);
        if (!cameraSection.equals(lastCameraSection)
                || renderDistance != lastRenderDistance
                || lookBucket != lastLookBucket
                || tickCount % 20 == 0) {
            lastCameraSection = cameraSection;
            lastRenderDistance = renderDistance;
            lastLookBucket = lookBucket;
            var view = new VisibleSetFeed.CameraView(
                    camera.x, camera.y, camera.z,
                    camera.lookX, camera.lookY, camera.lookZ,
                    renderDistance,
                    level.getMinSection(),
                    level.getMaxSection());
            // Real frustum from the last rendered frame's MVP, when it
            // is fresh and the camera has not moved far from it. Stale
            // or absent (first frames): distance-culled box only, which
            // over-includes and therefore cannot overclaim coverage.
            com.arzh.vexor.chronicx.visibility.Frustum frustum = null;
            if (lastMvp != null && tickCount - lastMvpTick <= 40) {
                double dx = camera.x - lastMvpCamX;
                double dy = camera.y - lastMvpCamY;
                double dz = camera.z - lastMvpCamZ;
                if (dx * dx + dy * dy + dz * dz <= 32.0 * 32.0) {
                    frustum = VisibleSetFeed.frustumFromCameraRelativeViewProjection(
                            lastMvp, lastMvpCamX, lastMvpCamY, lastMvpCamZ);
                }
            }
            var visible = VisibleSetFeed.compute(view, frustum, 0)
                    .stream()
                    .filter(k -> level.hasChunk(k.x(), k.z()))
                    .toList();
            runtime.setVisibleSections(visible, camera.x, camera.y, camera.z,
                    camera.lookX, camera.lookY, camera.lookZ);
        }


        if (++tickCount % LOG_EVERY_TICKS == 0) {
            LOGGER.info("[ChronicX] {} sprites={} templates={} skippedVanillaRebuilds={}",
                    runtime.summaryLine(),
                    probe.spriteKeys().size(), probe.cachedTemplates(),
                    skippedRebuildCount);
        }
    }

    private record CameraViewSnapshot(double x, double y, double z,
                                      double lookX, double lookY, double lookZ) {
    }

    private static CameraViewSnapshot cameraSnapshot() {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 position = camera.getPosition();
        Vector3f look = camera.getLookVector();
        return new CameraViewSnapshot(
                position.x, position.y, position.z, look.x, look.y, look.z);
    }
}
