package com.arzh.vexor.client.render.draw;

import com.arzh.vexor.client.render.core.SurfaceKind;

import java.util.List;
import java.util.Objects;

/**
 * Pure per-frame terrain draw orchestration. Takes a {@link DrawBatch},
 * walks it in pass order (opaque, cutout, translucent — {@link DrawBatch}
 * owns that rule), and for every entry asks the {@link TerrainGlPort} to
 * draw that one section with its own origin uniform.
 *
 * <p>Per-section drawing is a correctness rule, not a style choice: section
 * vertices are model-local, so each section needs its own
 * origin-minus-camera uniform. Entries are never merged across sections
 * here, even when their arena ranges touch.
 *
 * <p>Fail-open: any exception from the port trips the {@link GlFailureGate}
 * (logged once), the frame reports {@link DrawOutcome#FELL_BACK}, and later
 * frames short-circuit without touching the port. This method never throws
 * into the game loop.
 */
public final class TerrainDrawLoop {

    /** What a frame did, for the caller's fallback decision. */
    public enum DrawOutcome {
        /** VEXOR drew the batch. */
        DREW,
        /** Gate tripped (now or earlier); caller must render vanilla. */
        FELL_BACK,
        /** Batch was empty; nothing to draw, no fallback needed. */
        NOTHING_TO_DRAW
    }

    /** Per-frame result: outcome plus what was actually issued. */
    public record FrameReport(DrawOutcome outcome, int sectionsDrawn, long quadsDrawn) {
    }

    private final TerrainGlPort port;
    private final GlFailureGate gate;

    public TerrainDrawLoop(TerrainGlPort port, GlFailureGate gate) {
        this.port = Objects.requireNonNull(port, "port");
        this.gate = Objects.requireNonNull(gate, "gate");
    }

    public GlFailureGate gate() {
        return gate;
    }

    /**
     * Draws one frame's batch. Returns a report instead of throwing; on
     * {@link DrawOutcome#FELL_BACK} the caller renders the vanilla path for
     * these sections.
     */
    public FrameReport drawFrame(DrawBatch batch, FrameState frame) {
        Objects.requireNonNull(batch, "batch");
        Objects.requireNonNull(frame, "frame");
        if (gate.isTripped()) {
            return new FrameReport(DrawOutcome.FELL_BACK, 0, 0);
        }
        List<DrawBatch.DrawEntry> ordered = batch.orderedEntries();
        if (ordered.isEmpty()) {
            return new FrameReport(DrawOutcome.NOTHING_TO_DRAW, 0, 0);
        }

        int sectionsDrawn = 0;
        long quadsDrawn = 0;
        boolean frameBegun = false;
        try {
            port.beginFrame(frame);
            frameBegun = true;
            SurfaceKind currentPass = null;
            for (DrawBatch.DrawEntry entry : ordered) {
                if (entry.kind() != currentPass) {
                    currentPass = entry.kind();
                    port.beginPass(currentPass, frame);
                }
                float[] origin = new SectionTransform(entry.section())
                        .originMinusCamera(frame.cameraX(), frame.cameraY(), frame.cameraZ());
                port.drawSection(entry, origin);
                sectionsDrawn++;
                quadsDrawn += entry.quadCount();
            }
        } catch (RuntimeException failure) {
            gate.trip(String.valueOf(failure.getMessage()));
            return new FrameReport(DrawOutcome.FELL_BACK, sectionsDrawn, quadsDrawn);
        } finally {
            if (frameBegun) {
                try {
                    port.endFrame();
                } catch (RuntimeException restoreFailure) {
                    // State restore failing means the GL context is in
                    // trouble; trip the gate and let vanilla take over.
                    // Never let it escape into the game loop.
                    gate.trip("state restore failed: " + restoreFailure.getMessage());
                }
            }
        }
        if (gate.isTripped()) {
            return new FrameReport(DrawOutcome.FELL_BACK, sectionsDrawn, quadsDrawn);
        }
        return new FrameReport(DrawOutcome.DREW, sectionsDrawn, quadsDrawn);
    }
}
