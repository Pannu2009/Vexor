package com.arzh.vexor.runtime;

import java.util.Set;

/**
 * One Vexor module under {@link VexorRuntime} lifecycle management.
 *
 * <p>Contract: {@link #init(ModuleContext)} runs once, on the thread that
 * calls {@code VexorRuntime.start()}, after every module in
 * {@link #dependencies()} is {@link ModuleState#ACTIVE}. If init throws,
 * the module is {@link ModuleState#FAILED}, its dependents are
 * {@link ModuleState#SKIPPED}, and unrelated modules still start - one
 * broken module must not take the whole mod down. {@link #shutdown()}
 * runs in reverse init order and only for modules that reached ACTIVE;
 * it must tolerate being the last code that runs before JVM exit.
 */
public interface VexorModule {

    /** Unique, stable id, e.g. {@code "ChronicX"}. */
    String id();

    /** Ids that must be ACTIVE before this module initialises. */
    default Set<String> dependencies() {
        return Set.of();
    }

    void init(ModuleContext context) throws Throwable;

    default void shutdown() throws Throwable {
    }
}
