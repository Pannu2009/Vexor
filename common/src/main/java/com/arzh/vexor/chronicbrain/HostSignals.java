package com.arzh.vexor.chronicbrain;

/**
 * Signals only the host (NeoForge glue / ChronicX) can supply. Every
 * method defaults to UNKNOWN, so a host wires what it has and the
 * score renormalises around the rest. Reads must be cheap and
 * non-blocking; they run on the sampler thread every 250 ms.
 */
public interface HostSignals {

    /** Frame time p95 over recent frames, ms, or -1 if not fed. */
    default double frameP95Ms() {
        return -1.0;
    }

    /** Pending meshing jobs, or -1 if unknown. */
    default int meshingQueueDepth() {
        return -1;
    }

    /** Loaded chunk count, or -1 if unknown. */
    default int loadedChunks() {
        return -1;
    }

    /** CPU load ratio 0..1, or -1 if unknown. Drives background defer. */
    default double cpuRatio() {
        return -1.0;
    }

    /** GPU load ratio 0..1, or -1 if unknown (frame p95 is the proxy). */
    default double gpuRatio() {
        return -1.0;
    }

    /** Milliseconds since last player input/activity, or 0 if unknown.
     *  Drives idle maintenance; unknown must read 0, never "idle". */
    default long idleMs() {
        return 0L;
    }

    /** A host that supplies nothing; JVM signals still score. */
    HostSignals NONE = new HostSignals() { };
}
