package com.arzh.vexor.client.render.textbatch;

/** Why a batched run was submitted. Recorded in diagnostics counters. */
public enum FlushReason {
    /** Run reached capacity. */
    CAPACITY,
    /** Next quad uses a different texture atlas. */
    ATLAS_CHANGE,
    /** Next quad uses a different render-state key. */
    STATE_CHANGE,
    /** Caller asked for a flush. */
    EXPLICIT,
    /** Caller signalled end of frame. */
    FRAME_END
}
