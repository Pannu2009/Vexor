package com.arzh.vexor.runtime;

import java.util.Set;

/** Immutable snapshot of one module's registry entry. */
public record ModuleInfo(String id, ModuleState state, Set<String> dependencies,
                         long initMillis, String detail, Throwable failure) {

    public boolean isActive() {
        return state == ModuleState.ACTIVE;
    }
}
