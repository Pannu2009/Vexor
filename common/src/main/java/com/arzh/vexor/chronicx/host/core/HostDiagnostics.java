package com.arzh.vexor.chronicx.host.core;

import java.util.Map;

/**
 * Counters for the debug overlay and F3-style reporting (spec sections 9,
 * 10.2: debug values must stay sane). Plain longs, main-thread only.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 9, 10.2.
 * Clean-room: spec only.
 */
public final class HostDiagnostics {

    public long framesObserved;
    public long framesSuppressed;
    public long framesFellBack;
    public long sectionsEntered;
    public long sectionsDisposed;
    public long invalidations;
    public long meshRequestsOffered;
    public long meshResultsAccepted;
    public long meshResultsDiscardedStale;
    public long meshFailures;
    public long unknownLayerDrawsKeptVanilla;

    public record Snapshot(long framesObserved, long framesSuppressed, long framesFellBack,
                           int trackedSections, Map<SectionState, Integer> byState,
                           int queuedMeshRequests, double visibleCoverage,
                           SuppressionPolicy.Decision lastDecision) {
    }

    public Snapshot snapshot(SectionRegistry registry, MeshRequestQueue queue,
                             double visibleCoverage,
                             SuppressionPolicy.Decision lastDecision) {
        return new Snapshot(framesObserved, framesSuppressed, framesFellBack,
                registry.size(), registry.countsByState(), queue.size(),
                visibleCoverage, lastDecision);
    }

    /** One-line human summary, safe to log or draw in a debug overlay. */
    public String summaryLine(Snapshot s) {
        return "ChronicX host: decision=" + s.lastDecision()
                + " tracked=" + s.trackedSections()
                + " queued=" + s.queuedMeshRequests()
                + " coverage=" + String.format("%.3f", s.visibleCoverage())
                + " states=" + s.byState()
                + " frames(obs/sup/fallback)=" + s.framesObserved()
                + "/" + s.framesSuppressed() + "/" + s.framesFellBack();
    }
}
