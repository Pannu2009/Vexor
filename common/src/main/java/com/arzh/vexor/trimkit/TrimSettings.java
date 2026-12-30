package com.arzh.vexor.trimkit;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;

/**
 * Reads the shared Vexor options for TrimKit's gates. If the live options
 * are not reachable yet, callers get a fresh set of defaults so every gate
 * behaves as its default instead of failing.
 */
public final class TrimSettings {
    private TrimSettings() {
    }

    public static ChronicExtraOptions.ExtraSettings look() {
        try {
            return ChronicExtraOptions.get().extra;
        } catch (Throwable unreachable) {
            return new ChronicExtraOptions.ExtraSettings();
        }
    }

    public static ChronicExtraOptions.PerformanceSettings performance() {
        try {
            return ChronicExtraOptions.get().performance;
        } catch (Throwable unreachable) {
            return new ChronicExtraOptions.PerformanceSettings();
        }
    }
}
