package com.arzh.vexor.chronicstream;

/** Lazy-handle lifecycle for an on-demand resource. */
public enum StreamState {
    UNLOADED, QUEUED, LOADING, READY, EVICTED, FAILED, CANCELLED
}
