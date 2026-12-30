package com.arzh.vexor.dynamicfix.util;

import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;

/** Small shared helpers. */
public class CommonModUtil {

    @FunctionalInterface
    public interface SafeRunnable {
        void run() throws Throwable;
    }

    /** Runs the task, logging instead of propagating any failure. */
    public static void runWithoutCrash(SafeRunnable task, String errorMsg) {
        try {
            task.run();
        } catch (Throwable failure) {
            DynamicFixMixinPlugin.instance.logger.error(errorMsg, failure);
        }
    }
}
