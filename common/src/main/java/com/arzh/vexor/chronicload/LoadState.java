package com.arzh.vexor.chronicload;

/** Lifecycle of one deduplicated load request. */
public enum LoadState {
    QUEUED, RUNNING, DONE, FAILED, CANCELLED;

    public boolean isTerminal() {
        return this == DONE || this == FAILED || this == CANCELLED;
    }
}
