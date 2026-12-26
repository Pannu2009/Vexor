package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.draw.ArenaAllocator;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.host.fluid.FluidMesher;
import com.arzh.vexor.client.render.host.gl.DrawCommand;
import com.arzh.vexor.client.render.host.gl.DrawExecutor;
import com.arzh.vexor.client.render.host.gl.SectionDrawPlanner;
import com.arzh.vexor.client.render.host.lifecycle.FailOpenGuard;
import com.arzh.vexor.client.render.host.lifecycle.InvalidationTracker;
import com.arzh.vexor.client.render.host.lifecycle.RendererOwnership;
import com.arzh.vexor.client.render.host.mesher.BlockMesher;
import com.arzh.vexor.client.render.host.mesher.MeshResult;
import com.arzh.vexor.client.render.host.portal.PortalProducer;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.sight.FrustumPlanes;
import com.arzh.vexor.client.render.sight.PortalMask;
import com.arzh.vexor.client.render.sight.SightBudget;
import com.arzh.vexor.client.render.sight.SightWalker;
import com.arzh.vexor.client.render.vault.MeshPayload;
import com.arzh.vexor.client.render.vault.SectionVault;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * Lane 2 terrain draw wiring: snapshot → mesher → vault → planner → GL
 * executor, behind the ownership flag, fail-open to vanilla.
 *
 * <h2>Why this does not reuse bake.BakeCrew / host.RenderPipeline</h2>
 * Three landed-shape mismatches, each verified in the tree:
 * <ol>
 *   <li>{@code BakeCrew} invokes the snapshot supplier on a worker thread
 *       and wraps the snapshot in a private {@code CancellableSnapshot}
 *       that hides {@link SectionData}; {@code BlockMesher} needs the
 *       rich snapshot, and {@code ChunkSnapshotter} must run on the
 *       client thread. So this coordinator snapshots on the render
 *       thread (budgeted) and meshes on its own bounded workers.</li>
 *   <li>{@code BakePayload} is bytes + total quad count: no per-kind
 *       split, so RenderPipeline draws everything OPAQUE. Here
 *       {@link SectionMeshEncoder} groups by kind and the resident
 *       record keeps the counts.</li>
 *   <li>RenderPipeline currently does not compile against the landed
 *       vault ({@code vault.StoredMesh} does not exist; the type is
 *       {@code vault.MeshPayload}) and marks queue-full sections
 *       permanently vanilla. Here queue-full / arena-full / bake
 *       failure all retry later (failure with frame backoff).</li>
 * </ol>
 *
 * <h2>Modes and gates</h2>
 * Observation (default): the full pipeline runs and a draw plan is
 * computed every frame, but no GL draw is issued; uploads happen only
 * if {@code terrain.observeUpload=true}. Draw-attempt additionally
 * requires, every frame: renderer enabled in settings, no other
 * terrain renderer present (Majium/Sodium XOR), {@link RendererOwnership}
 * currently VEXOR, fail-open guard untripped, {@link AtlasGate} policy
 * satisfied, a ready {@link TerrainGlFramePort}, and a non-null
 * {@link FrameState}. Any gate failing skips the draw that same frame
 * (instant fallback) and, if VEXOR had claimed ownership, forces
 * ownership back to vanilla/other. Vanilla terrain is never suppressed
 * by this lane, so a skipped or failed draw can never black-screen.
 *
 * <h2>Threading</h2>
 * {@link #frame} and all {@code mark*}/{@code onWorld*} methods are
 * render-thread only. Workers only mesh/encode from immutable
 * snapshots and hand results back through a lock-free inbox; vault,
 * arena and GL are touched solely on the render thread.
 */
public final class TerrainCoordinator implements AutoCloseable {

    /** Render-thread snapshot source (platform: ChunkSnapshotter). */
    @FunctionalInterface
    public interface SnapshotSource {
        SectionData snapshot(SectionAddress section) throws Exception;
    }

    /** Minimal logging seam; platform binds it to the game logger. */
    public interface Log {
        void info(String message);

        void warn(String message, Throwable error);
    }

    public enum Outcome {
        /** Plan computed, nothing drawn (observation or blocked). */
        OBSERVED,
        /** Draw-attempt issued draws. */
        DREW,
        /** Draw attempted and failed; guard tripped, vanilla covers. */
        FELL_BACK,
        /** Nothing resident/visible to plan. */
        NOTHING
    }

    /** What one frame did, including why drawing was blocked, if it was. */
    public record FrameReport(Outcome outcome, TerrainMode mode,
                              int visibleSections, int residentSections,
                              int pendingSections, int plannedCommands,
                              long plannedQuads, String drawBlockReason) {
    }

    /** Monotonic diagnostics until {@link #resetWorld()}. */
    public record Counters(long frames, long snapshots, long submitted,
                           long meshed, long bakeFailures, long staleDropped,
                           long queueFull, long arenaSkips, long uploads,
                           long drawFrames, long drawFallbacks,
                           long dirtyDetected, long evicted) {
    }

    /** Worker result carrier; exactly one per accepted job. */
    private sealed interface JobResult {
        record Meshed(EncodedSectionMesh mesh) implements JobResult {
        }

        record Failed(SectionAddress section, long generation, String reason)
                implements JobResult {
        }
    }

    /** Render-thread resident state for one section. */
    private static final class Resident {
        ArenaAllocator.ArenaHandle handle = ArenaAllocator.ArenaHandle.EMPTY;
        int opaqueQuads;
        int cutoutQuads;
        int translucentQuads;
        long portalMask = PortalMask.OPEN;
        long fingerprint;
        boolean uploaded;

        int quadCount(SurfaceKind kind) {
            return switch (kind) {
                case OPAQUE -> opaqueQuads;
                case CUTOUT -> cutoutQuads;
                case TRANSLUCENT -> translucentQuads;
            };
        }
    }

    private final TerrainWiringConfig config;
    private final VexorSettings settings;
    private final RendererOwnership ownership;
    private final FailOpenGuard guard;
    private final BooleanSupplier otherRendererPresent;
    private final SnapshotSource snapshots;
    private final TerrainGlFramePort glPort; // nullable: observation only
    private final Log log;

    private final BlockMesher blockMesher = new BlockMesher();
    private final InvalidationTracker invalidation = new InvalidationTracker();
    private final SectionVault vault;
    private final ArenaAllocator arena;
    private final ThreadPoolExecutor workers;
    private final ConcurrentLinkedQueue<JobResult> inbox = new ConcurrentLinkedQueue<>();

    private final Map<SectionAddress, Resident> resident = new HashMap<>();
    private final Set<SectionAddress> inFlight = new HashSet<>();
    private final Map<SectionAddress, Long> retryAfterFrame = new HashMap<>();
    private int glBuffer; // 0 until first upload; owned by glPort
    private long frameIndex;
    private boolean ownershipClaimed;
    private String lastBlockReason;
    private Iterator<SectionAddress> pollCursor;

    private long snapshotsTaken, submitted, meshed, bakeFailures, staleDropped,
            queueFull, arenaSkips, uploads, drawFrames, drawFallbacks,
            dirtyDetected, evicted;

    public TerrainCoordinator(TerrainWiringConfig config,
                              VexorSettings settings,
                              RendererOwnership ownership,
                              FailOpenGuard guard,
                              BooleanSupplier otherRendererPresent,
                              SnapshotSource snapshots,
                              TerrainGlFramePort glPort,
                              Log log) {
        this.config = Objects.requireNonNull(config, "config");
        this.config.sanitise();
        this.settings = Objects.requireNonNull(settings, "settings");
        this.ownership = Objects.requireNonNull(ownership, "ownership");
        this.guard = Objects.requireNonNull(guard, "guard");
        this.otherRendererPresent =
                Objects.requireNonNull(otherRendererPresent, "otherRendererPresent");
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.glPort = glPort;
        this.log = Objects.requireNonNull(log, "log");
        this.vault = new SectionVault(config.vaultBytes());
        this.arena = new ArenaAllocator(config.arenaBytes());
        int threads = config.resolvedWorkerThreads();
        this.workers = new ThreadPoolExecutor(threads, threads,
                0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(config.queueCapacity),
                daemonFactory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    private static ThreadFactory daemonFactory() {
        AtomicInteger next = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable,
                    "vexor-terrain-mesh-" + next.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    public TerrainWiringConfig config() {
        return config;
    }

    public Counters counters() {
        return new Counters(frameIndex, snapshotsTaken, submitted, meshed,
                bakeFailures, staleDropped, queueFull, arenaSkips, uploads,
                drawFrames, drawFallbacks, dirtyDetected, evicted);
    }

    public int residentCount() {
        return resident.size();
    }

    // ------------------------------------------------------------------
    // Invalidation entry points (render thread). These are the seam a
    // future verified event or mixin calls; fingerprint polling below is
    // the event-free fallback that works today.
    // ------------------------------------------------------------------

    /** A block changed; dirties 1/2/4/8 sections via InvalidationTracker. */
    public void markBlockChanged(int blockX, int blockY, int blockZ) {
        invalidation.markBlockChanged(blockX, blockY, blockZ);
    }

    public void markSectionDirty(SectionAddress section) {
        invalidation.markSectionDirty(section);
    }

    /** Chunk column unloaded: drop residents, stale in-flight outcomes. */
    public void dropChunk(int chunkX, int chunkZ) {
        invalidation.dropChunk(chunkX, chunkZ);
        Iterator<Map.Entry<SectionAddress, Resident>> it =
                resident.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<SectionAddress, Resident> entry = it.next();
            SectionAddress section = entry.getKey();
            if (section.sx() == chunkX && section.sz() == chunkZ) {
                releaseResident(section, entry.getValue());
                it.remove();
                evicted++;
            }
        }
    }

    /** World/dimension exit: forget everything, keep workers and GL. */
    public void resetWorld() {
        invalidation.clearAll();
        for (Map.Entry<SectionAddress, Resident> entry : resident.entrySet()) {
            releaseResident(entry.getKey(), entry.getValue());
        }
        resident.clear();
        inFlight.clear();
        retryAfterFrame.clear();
        inbox.clear();
        vault.clear();
        pollCursor = null;
        relinquishOwnership("world reset");
    }

    @Override
    public void close() {
        resetWorld();
        workers.shutdownNow();
        if (glPort != null && glBuffer != 0) {
            try {
                glPort.dropBuffer(glBuffer);
            } catch (RuntimeException dropFailure) {
                log.warn("VEXOR terrain buffer drop failed", dropFailure);
            }
            glBuffer = 0;
        }
    }

    // ------------------------------------------------------------------
    // Frame
    // ------------------------------------------------------------------

    /**
     * Run one frame. {@code frameState} may be null (camera/matrix/atlas
     * not yet wired); observation still runs, drawing is blocked with a
     * named reason. Never throws into the game loop.
     */
    public FrameReport frame(SectionAddress cameraSection,
                             FrustumPlanes frustum,
                             FrameState frameState) {
        Objects.requireNonNull(cameraSection, "cameraSection");
        Objects.requireNonNull(frustum, "frustum");
        frameIndex++;
        try {
            return frameGuarded(cameraSection, frustum, frameState);
        } catch (Throwable unexpected) {
            // Last-resort fail-open: one bad frame must not kill the game.
            drawFallbacks++;
            relinquishOwnership("coordinator failure: " + unexpected);
            log.warn("VEXOR terrain frame failed; vanilla covers", unexpected);
            return new FrameReport(Outcome.FELL_BACK, config.mode, 0,
                    resident.size(), inFlight.size(), 0, 0,
                    "coordinator failure: " + unexpected);
        }
    }

    private FrameReport frameGuarded(SectionAddress cameraSection,
                                     FrustumPlanes frustum,
                                     FrameState frameState) {
        drainDirty();
        installOutcomes();
        evictFar(cameraSection);

        String blockReason = drawBlockReason(frameState);
        boolean mayDraw = blockReason == null;
        if (!mayDraw) {
            relinquishOwnership(blockReason);
            if (!blockReason.equals(lastBlockReason)) {
                lastBlockReason = blockReason;
                log.info("VEXOR terrain draw blocked: " + blockReason);
            }
        } else {
            lastBlockReason = null;
        }

        int radius = Math.min(settings.renderDistanceSections,
                config.maxRadiusSections);
        SightWalker.WalkResult walk;
        try {
            walk = SightWalker.walk(cameraSection, frustum,
                    this::portalMaskFor, radius,
                    new SightBudget(settings.sightVisitCap,
                            Math.max(settings.sightVisitCap, 1024)));
        } catch (RuntimeException sightFailure) {
            log.warn("VEXOR sight walk failed; vanilla covers", sightFailure);
            return new FrameReport(Outcome.FELL_BACK, config.mode, 0,
                    resident.size(), inFlight.size(), 0, 0,
                    "sight walk failed");
        }

        boolean wantUploads = mayDraw || config.observeUpload;
        int snapshotBudget = config.snapshotsPerFrame;
        int pending = 0;
        List<DrawBatch.DrawEntry> entries = new ArrayList<>();
        List<SectionAddress> translucentSections = new ArrayList<>();

        for (SectionAddress section : walk.sections()) {
            Resident state = resident.get(section);
            if (state != null) {
                if (wantUploads && !state.uploaded) {
                    tryUploadFromVault(section, state);
                }
                if (state.uploaded) {
                    addEntries(entries, section, state,
                            SurfaceKind.OPAQUE, SurfaceKind.CUTOUT);
                    if (state.translucentQuads > 0) {
                        translucentSections.add(section);
                    }
                }
                continue;
            }
            pending++;
            if (snapshotBudget > 0 && submitBake(section, cameraSection)) {
                snapshotBudget--;
            }
        }
        // Translucent sections far-to-near (coarse blend order; see
        // SectionMeshEncoder for the intra-section limit).
        translucentSections.sort(Comparator.comparingInt(
                (SectionAddress s) -> s.distanceSquaredTo(cameraSection))
                .reversed());
        for (SectionAddress section : translucentSections) {
            addEntries(entries, section, resident.get(section),
                    SurfaceKind.TRANSLUCENT);
        }

        pollDirtyFingerprints();

        List<DrawCommand> plan = SectionDrawPlanner.plan(entries);
        long plannedQuads = 0;
        for (DrawCommand command : plan) {
            plannedQuads += command.quadCount();
        }

        if (!mayDraw) {
            Outcome outcome = plan.isEmpty() && pending == 0
                    ? Outcome.NOTHING : Outcome.OBSERVED;
            return new FrameReport(outcome, config.mode, walk.sections().size(),
                    resident.size(), pending, plan.size(), plannedQuads,
                    blockReason);
        }
        if (plan.isEmpty()) {
            return new FrameReport(Outcome.NOTHING, config.mode,
                    walk.sections().size(), resident.size(), pending, 0, 0,
                    null);
        }
        boolean drew = guard.run("terrain-draw", () -> {
            glPort.beginFrame(frameState);
            try {
                new DrawExecutor(glPort, glPort.originSetter(),
                        glPort.passListener())
                        .execute(plan, glBuffer, frameState.cameraX(),
                                frameState.cameraY(), frameState.cameraZ());
            } finally {
                glPort.endFrame();
            }
        });
        if (!drew) {
            drawFallbacks++;
            relinquishOwnership("draw failed; guard tripped");
            return new FrameReport(Outcome.FELL_BACK, config.mode,
                    walk.sections().size(), resident.size(), pending,
                    plan.size(), plannedQuads,
                    "draw failed; fail-open guard tripped");
        }
        drawFrames++;
        return new FrameReport(Outcome.DREW, config.mode,
                walk.sections().size(), resident.size(), pending,
                plan.size(), plannedQuads, null);
    }

    /**
     * Every draw gate, in order. Null means draw-attempt may proceed.
     * Observation mode short-circuits first: it never claims ownership.
     */
    private String drawBlockReason(FrameState frameState) {
        if (config.mode != TerrainMode.DRAW_ATTEMPT) {
            return "observation mode (terrain.mode=observation)";
        }
        if (!settings.rendererEnabled) {
            return "renderer disabled in settings";
        }
        if (otherRendererPresent.getAsBoolean()) {
            return "another terrain renderer is present (Majium/Sodium XOR)";
        }
        if (guard.isTripped()) {
            return "fail-open guard tripped: "
                    + guard.trippedReason().orElse("unknown");
        }
        Optional<String> atlas = AtlasGate.drawBlockReason(config.atlasPolicy);
        if (atlas.isPresent()) {
            return atlas.get();
        }
        if (glPort == null) {
            return "no GL frame port wired";
        }
        Optional<String> port = glPort.drawBlockReason();
        if (port.isPresent()) {
            return port.get();
        }
        if (frameState == null) {
            return "no FrameState (camera/matrix/atlas not wired)";
        }
        // Claim ownership only once every other gate passes, and never
        // re-evaluate while the guard is tripped (evaluate() clears the
        // force-vanilla latch the guard set).
        if (!ownershipClaimed) {
            RendererOwnership.Decision decision = ownership.evaluate();
            ownershipClaimed = decision.vexorActive();
            if (!ownershipClaimed) {
                return "ownership denied: " + decision.reason();
            }
            log.info("VEXOR terrain ownership claimed: " + decision.reason());
        } else if (!ownership.isVexorActive()) {
            ownershipClaimed = false;
            return "ownership lost: " + ownership.lastReason();
        }
        return null;
    }

    private void relinquishOwnership(String reason) {
        if (ownershipClaimed) {
            ownershipClaimed = false;
            ownership.forceVanilla(reason);
            log.info("VEXOR terrain ownership relinquished: " + reason);
        }
    }

    // ------------------------------------------------------------------
    // Bake submission / install
    // ------------------------------------------------------------------

    /** Snapshot (render thread) and queue meshing. True if submitted. */
    private boolean submitBake(SectionAddress section,
                               SectionAddress cameraSection) {
        if (inFlight.contains(section)) {
            return false;
        }
        Long retryAfter = retryAfterFrame.get(section);
        if (retryAfter != null && frameIndex < retryAfter) {
            return false;
        }
        SectionData data;
        try {
            data = snapshots.snapshot(section);
            snapshotsTaken++;
        } catch (Exception snapshotFailure) {
            bakeFailures++;
            retryAfterFrame.put(section,
                    frameIndex + config.failureBackoffFrames);
            log.warn("VEXOR snapshot failed for " + section, snapshotFailure);
            return false;
        }
        if (data == null || !section.equals(data.address())) {
            bakeFailures++;
            retryAfterFrame.put(section,
                    frameIndex + config.failureBackoffFrames);
            return false;
        }
        long generation = invalidation.generationOf(section);
        long fingerprint = SectionFingerprint.of(data);
        inFlight.add(section);
        try {
            workers.execute(() -> meshOnWorker(section, data, fingerprint,
                    generation));
        } catch (RejectedExecutionException queueFullFailure) {
            // Not a failure: retry next frame, never permanent vanilla.
            inFlight.remove(section);
            queueFull++;
            return false;
        }
        submitted++;
        return true;
    }

    private void meshOnWorker(SectionAddress section, SectionData data,
                              long fingerprint, long generation) {
        try {
            MeshResult blockMesh = blockMesher.mesh(data);
            if (blockMesh.cancelled() || data.cancelled()) {
                inbox.add(new JobResult.Failed(section, generation,
                        "snapshot cancelled"));
                return;
            }
            EncodedSectionMesh mesh = SectionMeshEncoder.encode(section,
                    blockMesh, FluidMesher.mesh(data),
                    PortalProducer.computeMask(data), fingerprint, generation);
            inbox.add(new JobResult.Meshed(mesh));
        } catch (Throwable meshFailure) {
            inbox.add(new JobResult.Failed(section, generation,
                    meshFailure.getClass().getSimpleName() + ": "
                            + meshFailure.getMessage()));
        }
    }

    /** Render-thread install: vault put, then arena upload if wanted. */
    private void installOutcomes() {
        int budget = config.installsPerFrame;
        JobResult result;
        while (budget > 0 && (result = inbox.poll()) != null) {
            budget--;
            if (result instanceof JobResult.Failed failed) {
                inFlight.remove(failed.section());
                if (invalidation.isCurrent(failed.section(),
                        failed.generation())) {
                    bakeFailures++;
                    retryAfterFrame.put(failed.section(),
                            frameIndex + config.failureBackoffFrames);
                } else {
                    staleDropped++;
                }
                continue;
            }
            EncodedSectionMesh mesh = ((JobResult.Meshed) result).mesh();
            SectionAddress section = mesh.section();
            inFlight.remove(section);
            if (!invalidation.isCurrent(section, mesh.generation())) {
                staleDropped++;
                continue;
            }
            retryAfterFrame.remove(section);
            vault.put(section, new MeshPayload(mesh.vertexBytes(),
                    new byte[0], mesh.quadCount()));
            Resident state = resident.computeIfAbsent(section,
                    key -> new Resident());
            releaseArena(state);
            state.opaqueQuads = mesh.opaqueQuads();
            state.cutoutQuads = mesh.cutoutQuads();
            state.translucentQuads = mesh.translucentQuads();
            state.portalMask = mesh.portalMask();
            state.fingerprint = mesh.fingerprint();
            state.uploaded = mesh.isEmpty();
            meshed++;
            if (!mesh.isEmpty()
                    && (config.mode == TerrainMode.DRAW_ATTEMPT
                    || config.observeUpload)) {
                upload(section, state, mesh.vertexBytes());
            }
        }
    }

    /** Upload from the vault copy (arena was full / observation flip). */
    private void tryUploadFromVault(SectionAddress section, Resident state) {
        if (state.opaqueQuads + state.cutoutQuads
                + state.translucentQuads == 0) {
            state.uploaded = true;
            return;
        }
        Optional<MeshPayload> payload = vault.get(section);
        if (payload.isEmpty()) {
            // Vault evicted it and arena never got it: re-bake.
            resident.remove(section);
            return;
        }
        upload(section, state, payload.get().packedVertices());
    }

    private void upload(SectionAddress section, Resident state, byte[] bytes) {
        if (glPort == null) {
            return;
        }
        if (!guard.isEnabled()) {
            return;
        }
        ArenaAllocator.ArenaHandle handle = arena.allocate(bytes.length);
        if (handle.isEmpty()) {
            arenaSkips++;
            return; // stays resident-unuploaded; retried when visible
        }
        boolean ok = guard.run("terrain-upload", () -> {
            if (glBuffer == 0) {
                glBuffer = glPort.makeBuffer(config.arenaBytes());
            }
            glPort.writeBuffer(glBuffer, handle.offsetBytes(),
                    ByteBuffer.wrap(bytes));
        });
        if (!ok) {
            arena.free(handle);
            relinquishOwnership("upload failed; guard tripped");
            return;
        }
        state.handle = handle;
        state.uploaded = true;
        uploads++;
    }

    // ------------------------------------------------------------------
    // Dirty handling, eviction, helpers
    // ------------------------------------------------------------------

    private void drainDirty() {
        for (SectionAddress section : invalidation.drainDirty()) {
            Resident state = resident.remove(section);
            if (state != null) {
                releaseResident(section, state);
            }
            retryAfterFrame.remove(section);
        }
    }

    /**
     * Event-free dirty detection: re-snapshot a budgeted round-robin of
     * resident sections and compare fingerprints. See
     * {@link SectionFingerprint} for cost/latency honesty.
     */
    private void pollDirtyFingerprints() {
        int budget = config.dirtyPollPerFrame;
        if (budget <= 0 || resident.isEmpty()) {
            return;
        }
        if (pollCursor == null || !pollCursor.hasNext()) {
            pollCursor = new ArrayList<>(resident.keySet()).iterator();
        }
        while (budget > 0 && pollCursor.hasNext()) {
            SectionAddress section = pollCursor.next();
            Resident state = resident.get(section);
            if (state == null || inFlight.contains(section)) {
                continue;
            }
            budget--;
            try {
                SectionData fresh = snapshots.snapshot(section);
                snapshotsTaken++;
                if (fresh != null
                        && SectionFingerprint.of(fresh) != state.fingerprint) {
                    dirtyDetected++;
                    invalidation.markSectionDirty(section);
                }
            } catch (Exception pollFailure) {
                log.warn("VEXOR dirty poll failed for " + section,
                        pollFailure);
            }
        }
    }

    private void evictFar(SectionAddress cameraSection) {
        int keepRadius = Math.min(settings.renderDistanceSections,
                config.maxRadiusSections) + 2;
        int keepRadiusSq = keepRadius * keepRadius;
        Iterator<Map.Entry<SectionAddress, Resident>> it =
                resident.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<SectionAddress, Resident> entry = it.next();
            if (entry.getKey().distanceSquaredTo(cameraSection)
                    > keepRadiusSq) {
                releaseResident(entry.getKey(), entry.getValue());
                it.remove();
                evicted++;
            }
        }
    }

    private long portalMaskFor(SectionAddress section) {
        Resident state = resident.get(section);
        return state == null ? PortalMask.OPEN : state.portalMask;
    }

    private void addEntries(List<DrawBatch.DrawEntry> entries,
                            SectionAddress section, Resident state,
                            SurfaceKind... kinds) {
        if (state == null || state.handle.isEmpty()) {
            return;
        }
        for (SurfaceKind kind : kinds) {
            int quads = state.quadCount(kind);
            if (quads <= 0) {
                continue;
            }
            int quadsBefore = switch (kind) {
                case OPAQUE -> 0;
                case CUTOUT -> state.opaqueQuads;
                case TRANSLUCENT -> state.opaqueQuads + state.cutoutQuads;
            };
            entries.add(new DrawBatch.DrawEntry(section, kind,
                    state.handle.offsetBytes()
                            + quadsBefore * QuadVertexLayout.QUAD_BYTES,
                    quads));
        }
    }

    private void releaseArena(Resident state) {
        if (!state.handle.isEmpty()) {
            arena.free(state.handle);
            state.handle = ArenaAllocator.ArenaHandle.EMPTY;
        }
        state.uploaded = false;
    }

    private void releaseResident(SectionAddress section, Resident state) {
        releaseArena(state);
        vault.evict(section);
    }
}
