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

    /** Visible-set cap; render distance 32 box is ~100k sections. */
    private static final int MAX_VISIBLE_SECTIONS = 4096;

    private static HostRuntime runtime;
    private static com.arzh.vexor.chronicx.host.draw.ChronicXDrawBridge bridge;
    private static ClientLevelWorldProbe probe;
    private static ClientLevel probeLevel;
    private static SectionKey lastCameraSection;
    private static int lastRenderDistance = -1;
    private static long tickCount;

    private ChronicXHost() {
    }

    /** Create the runtime and register client lifecycle listeners. */
    public static synchronized void init(IEventBus modBus) {
        if (runtime != null) {
            return;
        }
        // ChronicX is the terrain renderer. Default suppress
        // (ChronicExtra config), vanilla fallback per layer on any failure.
        // Override: -Dvexor.chronicx.mode=off|observe|suppress
        com.arzh.vexor.chronicextra.ChronicExtraOptions extra =
                com.arzh.vexor.chronicextra.ChronicExtraOptions.get();
        String modeProp = System.getProperty("vexor.chronicx.mode", extra.chronicx.mode);
        HostMode mode = switch (modeProp.toLowerCase()) {
            case "observe" -> HostMode.OBSERVE;
            case "suppress" -> HostMode.SUPPRESS;
            default -> HostMode.OFF;
        };
        HostConfig cfg = HostConfig.validated(mode, extra.chronicx.workerThreads, true,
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
        if (runtime == null || probeLevel == null) {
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
        if (runtime == null || probeLevel == null) return;
        CameraViewSnapshot camera = cameraSnapshot();
        runtime.invalidateSection(new SectionKey(x, y, z),
                camera.x, camera.y, camera.z, camera.lookX, camera.lookY, camera.lookZ);
    }

    /** Resource/atlas reload: drop meshes, re-mesh from fresh probe. */
    public static synchronized void onAllChanged() {
        if (runtime == null) return;
        runtime.reset();
        if (bridge != null) bridge.onLevelUnload();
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
        if (!cameraSection.equals(lastCameraSection)
                || renderDistance != lastRenderDistance
                || tickCount % 20 == 0) {
            lastCameraSection = cameraSection;
            lastRenderDistance = renderDistance;
            var view = new VisibleSetFeed.CameraView(
                    camera.x, camera.y, camera.z,
                    camera.lookX, camera.lookY, camera.lookZ,
                    renderDistance,
                    Math.max(level.getMinSection(), cameraSection.y() - 8),
                    Math.min(level.getMaxSection(), cameraSection.y() + 9));
            var visible = VisibleSetFeed.compute(view, null, MAX_VISIBLE_SECTIONS * 2)
                    .stream()
                    .filter(k -> level.hasChunk(k.x(), k.z()))
                    .limit(MAX_VISIBLE_SECTIONS)
                    .toList();
            runtime.setVisibleSections(visible, camera.x, camera.y, camera.z,
                    camera.lookX, camera.lookY, camera.lookZ);
        }


        if (++tickCount % LOG_EVERY_TICKS == 0) {
            LOGGER.info("[ChronicX] {} sprites={} templates={}",
                    runtime.summaryLine(),
                    probe.spriteKeys().size(), probe.cachedTemplates());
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
