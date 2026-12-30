package com.arzh.vexor.chroniccore;

/**
 * Implemented by the meshing pipeline (ChronicX). Lets ChronicBrain
 * slow or pause background meshing under memory pressure, because a
 * meshing backlog is future allocation already promised.
 *
 * <p>Thread-affinity: calls arrive on the ChronicBrain sampler thread
 * and must be non-blocking hand-offs. Caps are temporary and in-memory
 * only; saved user settings are never rewritten. Every call is
 * reversible and idempotent.
 */
public interface MeshingGate {

    /** Sentinel worker cap meaning "no cap, use the configured count". */
    int UNCAPPED = Integer.MAX_VALUE;

    /** How queued chunk/meshing work should be ordered under backlog. */
    enum ChunkOrder {
        /** Arrival order; no reprioritisation needed. */
        FIFO,
        /** Nearest chunks first; far work still runs, just later. */
        NEAREST_FIRST,
        /** Only chunks inside the radius run; far work is deferred. */
        NEAREST_ONLY
    }

    /** Radius sentinel: order only, no radius limit. */
    int NO_RADIUS_LIMIT = -1;

    /** Pending meshing jobs, or -1 if not tracked. Cheap read. */
    default int queueDepth() {
        return -1;
    }

    /** Configured worker count, or -1 if not exposed. */
    default int workerCount() {
        return -1;
    }

    /** Cap active meshing workers; {@link #UNCAPPED} lifts the cap. */
    void setWorkerCap(int maxWorkers);

    /** Pause or resume all background meshing. */
    void setPaused(boolean paused);

    /**
     * Pause meshing except sections needed for the visible set
     * (CRITICAL). Default falls back to a full pause for pipelines
     * that cannot tell visible sections apart.
     */
    default void setPausedExceptVisible(boolean paused) {
        setPaused(paused);
    }

    /**
     * Reprioritise the chunk/meshing queue: nearest-first, or
     * nearest-only inside {@code radiusChunks} (far work deferred,
     * never dropped, never unloaded). Default no-op for pipelines
     * that already order nearest-first. Sampler-thread call: store
     * the policy in a volatile and let the owning (main) thread
     * apply it to its queue; never reorder host state off-thread.
     */
    default void setChunkOrder(ChunkOrder order, int radiusChunks) {
    }
}
