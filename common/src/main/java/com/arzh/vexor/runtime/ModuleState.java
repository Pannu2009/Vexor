package com.arzh.vexor.runtime;

/** Lifecycle state of a module registered with {@link VexorRuntime}. */
public enum ModuleState {
    REGISTERED,
    INITIALIZING,
    ACTIVE,
    /** Init threw. The runtime kept going; see {@link ModuleInfo#failure()}. */
    FAILED,
    /** Never initialised: a dependency failed/was missing, or a cycle. */
    SKIPPED,
    STOPPING,
    STOPPED
}
