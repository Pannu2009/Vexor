package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.bake.BakeCrew;
import com.arzh.vexor.client.render.bake.BakeOutcome;
import com.arzh.vexor.client.render.bake.BakeTicket;
import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.bake.SectionSnapshot;
import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.ArenaAllocator;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.TerrainDrawLoop;
import com.arzh.vexor.client.render.sight.FrustumPlanes;
import com.arzh.vexor.client.render.sight.SightBudget;
import com.arzh.vexor.client.render.sight.SightWalker;
import com.arzh.vexor.client.render.vault.SectionVault;
import com.arzh.vexor.client.render.vault.MeshPayload;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Inter-module pipeline: sight -&gt; bake -&gt; vault -&gt; arena/upload -&gt;
 * draw loop, orchestrated on the render thread with worker outcomes
 * arriving through a thread-safe inbox.
 *
 * <p>Fail-open everywhere: renderer disabled, sight failure, bake failure,
 * arena exhaustion, or GL gate trip all report fallback/skip and count it;
 * nothing throws into the game loop. Sections without a resident mesh are
 * submitted for baking and drawn by vanilla until the mesh lands — the
 * frame never waits on workers.
 *
 * <p>One arena range per section, drawn as OPAQUE: the current payload
 * carries no per-surface-kind split (mesher gap, logged in GAPS.md).
 */
public final class RenderPipeline implements AutoCloseable {

    /** 64 MiB arena: ~524k quads at 128 B/quad; see design note. */
    public static final int DEFAULT_ARENA_BYTES = 64 * 1024 * 1024;
    /** 256 MiB CPU-side vault budget (4x arena) for re-upload without re-bake. */
    public static final long DEFAULT_VAULT_BYTES = 256L * 1024 * 1024;

    /** Diagnostics counters; monotonic until reset. */
    public record Counters(long frames, long fallbacks, long submitted,
                           long meshed, long bakeFallbacks, long cancelled,
                           long arenaSkips, long sectionsDrawn) {
    }

    /** What one pipeline frame did. */
    public record FrameResult(TerrainDrawLoop.DrawOutcome outcome,
                              int visibleSections, int pendingSections,
                              int vanillaSections, long quadsDrawn) {
    }

    private final HostConfig config;
    private final BakeCrew crew;
    private final Function<SectionAddress, Supplier<SectionSnapshot>> snapshots;
    private final SightWalker.PortalLookup portals;
    private final SectionVault vault;
    private final ArenaAllocator arena;
    private final GlBridge bridge;
    private final int arenaBuffer;
    private final TerrainDrawLoop drawLoop;

    private final ConcurrentLinkedQueue<BakeOutcome> inbox = new ConcurrentLinkedQueue<>();
    private final Map<SectionAddress, ArenaAllocator.ArenaHandle> resident = new HashMap<>();
    private final Map<SectionAddress, Integer> residentQuads = new HashMap<>();
    private final Set<SectionAddress> inFlight = new HashSet<>();
    private final Set<SectionAddress> vanilla = new HashSet<>();
    private final Map<SectionAddress, BakeTicket> tickets = new HashMap<>();

    private long frames, fallbacks, submitted, meshed, bakeFallbacks,
            cancelled, arenaSkips, sectionsDrawnTotal;

    public RenderPipeline(HostConfig config, BakeCrew crew,
                          Function<SectionAddress, Supplier<SectionSnapshot>> snapshots,
                          SightWalker.PortalLookup portals,
                          SectionVault vault, ArenaAllocator arena,
                          GlBridge bridge, int arenaBuffer,
                          TerrainDrawLoop drawLoop) {
        this.config = Objects.requireNonNull(config, "config");
        this.crew = Objects.requireNonNull(crew, "crew");
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.portals = Objects.requireNonNull(portals, "portals");
        this.vault = Objects.requireNonNull(vault, "vault");
        this.arena = Objects.requireNonNull(arena, "arena");
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.arenaBuffer = arenaBuffer;
        this.drawLoop = Objects.requireNonNull(drawLoop, "drawLoop");
    }

    public Counters counters() {
        return new Counters(frames, fallbacks, submitted, meshed,
                bakeFallbacks, cancelled, arenaSkips, sectionsDrawnTotal);
    }

    /** Invalidate one section: free arena range, drop vault entry, re-bake on sight. */
    public void invalidate(SectionAddress section) {
        ArenaAllocator.ArenaHandle handle = resident.remove(section);
        if (handle != null && !handle.isEmpty()) {
            arena.free(handle);
        }
        residentQuads.remove(section);
        vault.evict(section);
        vanilla.remove(section);
    }

    /** Dimension change / shutdown of world state; GL close stays caller's. */
    public void resetWorld() {
        for (BakeTicket ticket : tickets.values()) {
            ticket.cancel();
        }
        tickets.clear();
        inFlight.clear();
        inbox.clear();
        for (ArenaAllocator.ArenaHandle handle : resident.values()) {
            if (!handle.isEmpty()) {
                arena.free(handle);
            }
        }
        resident.clear();
        residentQuads.clear();
        vanilla.clear();
        vault.clear();
    }

    @Override
    public void close() {
        resetWorld();
    }

    /**
     * Run one frame. {@code cameraSection} is the sight-walk start;
     * {@code frame} carries camera/matrix/atlas for the draw loop.
     */
    public FrameResult frame(SectionAddress cameraSection,
                             FrustumPlanes frustum, FrameState frame) {
        Objects.requireNonNull(cameraSection, "cameraSection");
        Objects.requireNonNull(frustum, "frustum");
        Objects.requireNonNull(frame, "frame");
        frames++;
        if (!config.renderer().rendererEnabled) {
            fallbacks++;
            return new FrameResult(TerrainDrawLoop.DrawOutcome.FELL_BACK, 0, 0, 0, 0);
        }
        drainInbox();
        SightWalker.WalkResult walk;
        try {
            int radius = config.renderer().renderDistanceSections;
            SightBudget budget = new SightBudget(
                    config.renderer().sightVisitCap,
                    Math.max(config.renderer().sightVisitCap, 1024));
            walk = SightWalker.walk(cameraSection, frustum, portals, radius, budget);
        } catch (RuntimeException sightFailure) {
            fallbacks++;
            return new FrameResult(TerrainDrawLoop.DrawOutcome.FELL_BACK, 0, 0, 0, 0);
        }

        DrawBatch batch = new DrawBatch();
        int pending = 0;
        int vanillaCount = 0;
        for (SectionAddress section : walk.sections()) {
            ArenaAllocator.ArenaHandle handle = resident.get(section);
            if (handle != null) {
                int quads = residentQuads.getOrDefault(section, 0);
                if (quads > 0) {
                    batch.add(new DrawBatch.DrawEntry(
                            section, SurfaceKind.OPAQUE, handle.offsetBytes(), quads));
                }
            } else if (vanilla.contains(section)) {
                vanillaCount++;
            } else {
                pending++;
                submitBake(section, cameraSection);
            }
        }

        TerrainDrawLoop.FrameReport report = drawLoop.drawFrame(batch, frame);
        sectionsDrawnTotal += report.sectionsDrawn();
        if (report.outcome() == TerrainDrawLoop.DrawOutcome.FELL_BACK) {
            fallbacks++;
        }
        return new FrameResult(report.outcome(), walk.sections().size(),
                pending, vanillaCount, report.quadsDrawn());
    }

    private void submitBake(SectionAddress section, SectionAddress cameraSection) {
        if (inFlight.contains(section)) {
            return;
        }
        SectionRef ref = new SectionRef(section.sx(), section.sy(), section.sz());
        long distance = section.distanceSquaredTo(cameraSection);
        Optional<BakeTicket> ticket;
        try {
            ticket = crew.submit(ref, distance, snapshots.apply(section), inbox::add);
        } catch (RuntimeException submitFailure) {
            vanilla.add(section);
            bakeFallbacks++;
            return;
        }
        if (ticket.isPresent()) {
            inFlight.add(section);
            tickets.put(section, ticket.get());
            submitted++;
        } else {
            // Queue full: vanilla covers this section until a later frame.
            vanilla.add(section);
        }
    }

    /** Render-thread only: apply worker outcomes to vault/arena/GL upload. */
    private void drainInbox() {
        BakeOutcome outcome;
        while ((outcome = inbox.poll()) != null) {
            SectionRef ref = outcome.section();
            SectionAddress section = new SectionAddress(ref.x(), ref.y(), ref.z());
            inFlight.remove(section);
            tickets.remove(section);
            if (outcome instanceof BakeOutcome.Meshed meshedOutcome) {
                install(section, meshedOutcome);
            } else if (outcome instanceof BakeOutcome.VanillaFallback) {
                vanilla.add(section);
                bakeFallbacks++;
            } else {
                cancelled++;
            }
        }
    }

    private void install(SectionAddress section, BakeOutcome.Meshed outcome) {
        byte[] vertexBytes = outcome.payload().vertexBytes();
        int quads = outcome.payload().quadCount();
        // Transport -> stored, once, no copy: BakePayload ownership
        // already transferred to us. (StoredMesh duplicate removed;
        // vault.MeshPayload is the one stored payload type.)
        vault.put(section, MeshPayload.adopt(vertexBytes, new byte[0], quads));
        ArenaAllocator.ArenaHandle old = resident.remove(section);
        if (old != null && !old.isEmpty()) {
            arena.free(old);
        }
        if (quads == 0 || vertexBytes.length == 0) {
            residentQuads.put(section, 0);
            resident.put(section, ArenaAllocator.ArenaHandle.EMPTY);
            meshed++;
            return;
        }
        ArenaAllocator.ArenaHandle handle = arena.allocate(vertexBytes.length);
        if (handle.isEmpty()) {
            // Arena full: skip VEXOR draw for this section, vanilla covers.
            arenaSkips++;
            vanilla.add(section);
            return;
        }
        try {
            bridge.writeBuffer(arenaBuffer, handle.offsetBytes(),
                    ByteBuffer.wrap(vertexBytes));
        } catch (RuntimeException uploadFailure) {
            arena.free(handle);
            vanilla.add(section);
            bakeFallbacks++;
            return;
        }
        resident.put(section, handle);
        residentQuads.put(section, quads);
        vanilla.remove(section);
        meshed++;
    }
}
