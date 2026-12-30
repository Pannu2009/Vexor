package com.arzh.vexor.dynamicfix.neoforge.load;

/** Counts in-flight server/data reloads so caches can stay out of their way. */
public final class MinecraftServerReloadTracker {
    public static int ACTIVE_RELOADS = 0;

    private MinecraftServerReloadTracker() {
    }

    public static boolean isReloadActive() {
        return ACTIVE_RELOADS > 0;
    }
}
