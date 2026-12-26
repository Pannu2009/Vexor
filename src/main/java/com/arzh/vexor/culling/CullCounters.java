package com.arzh.vexor.culling;

import java.util.concurrent.atomic.AtomicLong;

/** Diagnostics counters; plain atomics, snapshot for overlay/debug. */
public final class CullCounters {

    private final AtomicLong facesCulled = new AtomicLong();
    private final AtomicLong facesDrawn = new AtomicLong();
    private final AtomicLong facesDrawnUnknown = new AtomicLong();
    private final AtomicLong facesDrawnGateOff = new AtomicLong();
    private final AtomicLong sectionsSkipped = new AtomicLong();
    private final AtomicLong entityRendersSkipped = new AtomicLong();
    private final AtomicLong entityTicksSkipped = new AtomicLong();
    private final AtomicLong exemptionsApplied = new AtomicLong();

    void faceCulled() { facesCulled.incrementAndGet(); }
    void faceDrawn() { facesDrawn.incrementAndGet(); }
    void faceDrawnUnknown() { facesDrawnUnknown.incrementAndGet(); }
    void faceDrawnGateOff() { facesDrawnGateOff.incrementAndGet(); }
    void sectionSkipped() { sectionsSkipped.incrementAndGet(); }
    void entityRenderSkipped() { entityRendersSkipped.incrementAndGet(); }
    void entityTickSkipped() { entityTicksSkipped.incrementAndGet(); }
    void exemptionApplied() { exemptionsApplied.incrementAndGet(); }

    public record Snapshot(long facesCulled, long facesDrawn, long facesDrawnUnknown,
                           long facesDrawnGateOff, long sectionsSkipped,
                           long entityRendersSkipped, long entityTicksSkipped,
                           long exemptionsApplied) {
    }

    public Snapshot snapshot() {
        return new Snapshot(facesCulled.get(), facesDrawn.get(), facesDrawnUnknown.get(),
                facesDrawnGateOff.get(), sectionsSkipped.get(),
                entityRendersSkipped.get(), entityTicksSkipped.get(),
                exemptionsApplied.get());
    }
}
