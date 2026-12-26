package com.arzh.vexor.client.render.extras;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-area diagnostics for the extras wiring. Kept separate from
 * {@code DecisionCounters}, whose fields were reused across areas
 * (particle-cap rejections landed in a distance field); here every
 * counter means exactly what its name says. Plain atomics, snapshot
 * for overlay/debug. Counters only ever increase.
 */
public final class ExtrasCounters {

    final AtomicLong entityDrawn = new AtomicLong();
    final AtomicLong entityDrawnGateOff = new AtomicLong();
    final AtomicLong entityExempt = new AtomicLong();
    final AtomicLong entitySkippedDistance = new AtomicLong();
    final AtomicLong entitySkippedOccluded = new AtomicLong();
    final AtomicLong entityFailOpen = new AtomicLong();
    final AtomicLong particleAdmitted = new AtomicLong();
    final AtomicLong particleRejected = new AtomicLong();
    final AtomicLong particleFailOpen = new AtomicLong();
    final AtomicLong toastShown = new AtomicLong();
    final AtomicLong toastCoalesced = new AtomicLong();
    final AtomicLong toastDroppedFull = new AtomicLong();
    final AtomicLong toastFailOpen = new AtomicLong();
    final AtomicLong weatherCalls = new AtomicLong();
    final AtomicLong weatherUnitsSaved = new AtomicLong();
    final AtomicLong weatherFailOpen = new AtomicLong();

    public record Snapshot(long entityDrawn, long entityDrawnGateOff, long entityExempt,
                           long entitySkippedDistance, long entitySkippedOccluded,
                           long entityFailOpen,
                           long particleAdmitted, long particleRejected, long particleFailOpen,
                           long toastShown, long toastCoalesced, long toastDroppedFull,
                           long toastFailOpen,
                           long weatherCalls, long weatherUnitsSaved, long weatherFailOpen) {
    }

    public Snapshot snapshot() {
        return new Snapshot(entityDrawn.get(), entityDrawnGateOff.get(), entityExempt.get(),
                entitySkippedDistance.get(), entitySkippedOccluded.get(), entityFailOpen.get(),
                particleAdmitted.get(), particleRejected.get(), particleFailOpen.get(),
                toastShown.get(), toastCoalesced.get(), toastDroppedFull.get(),
                toastFailOpen.get(),
                weatherCalls.get(), weatherUnitsSaved.get(), weatherFailOpen.get());
    }

    public String summary() {
        Snapshot s = snapshot();
        return "entity[drawn=" + s.entityDrawn() + " gateOff=" + s.entityDrawnGateOff()
                + " exempt=" + s.entityExempt() + " distSkip=" + s.entitySkippedDistance()
                + " occlSkip=" + s.entitySkippedOccluded() + " failOpen=" + s.entityFailOpen() + "]"
                + " particle[admitted=" + s.particleAdmitted() + " rejected=" + s.particleRejected()
                + " failOpen=" + s.particleFailOpen() + "]"
                + " toast[shown=" + s.toastShown() + " coalesced=" + s.toastCoalesced()
                + " droppedFull=" + s.toastDroppedFull() + " failOpen=" + s.toastFailOpen() + "]"
                + " weather[calls=" + s.weatherCalls() + " saved=" + s.weatherUnitsSaved()
                + " failOpen=" + s.weatherFailOpen() + "]";
    }
}
