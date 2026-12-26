package com.arzh.vexor.diagnostics;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** Log-once bridge from mixin handlers to {@link MixinDiagnostics}. */
public final class MixinDiagnosticsLog {
    private static final Logger LOGGER = LogUtils.getLogger();

    private MixinDiagnosticsLog() {}

    /** Call at the top of every mixin handler; logs only the first time. */
    public static void mark(String mixinName) {
        if (MixinDiagnostics.markApplied(mixinName)) {
            LOGGER.info("VEXOR mixin applied and observed: {}", mixinName);
        }
    }

    public static void logSummary(String when) {
        LOGGER.info("{} ({})", MixinDiagnostics.summaryLine(), when);
    }
}
