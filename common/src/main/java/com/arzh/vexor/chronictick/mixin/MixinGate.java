package com.arzh.vexor.chronictick.mixin;

import com.arzh.vexor.chronictick.ChronicTickArea;
import com.arzh.vexor.debugmodule.SafeMode;
import com.arzh.vexor.chronictick.config.ChronicTickOptions;

/**
 * Pure decision logic for whether a ChronicTick mixin may be applied.
 *
 * <p>Fail-open by design: when the options are unknown, or the mixin class
 * does not belong to a recognised area, the mixin is applied. A config
 * problem must never silently strip optimisations (or, worse, leave a
 * half-applied set that other code assumed was present); only an explicit
 * {@code false} in config turns a mixin off. Runtime behaviour inside each
 * mixin must still check the live options snapshot, because mixin
 * application happens once at class-load time and a later config reload
 * cannot un-apply a mixin.
 */
public final class MixinGate {

    private MixinGate() {
    }

    /**
     * @param options        early options snapshot, may be {@code null} if the
     *                       config could not be read yet
     * @param mixinClassName fully qualified mixin class name
     * @return {@code true} if the mixin should be applied
     */
    public static boolean shouldApply(ChronicTickOptions options, String mixinClassName) {
        if (SafeMode.isEnabled()) {
            return false;
        }
        if (options == null) {
            return true;
        }
        if (!options.enabled()) {
            return false;
        }
        ChronicTickArea area = ChronicTickArea.fromMixinClassName(mixinClassName);
        if (area == null) {
            return true;
        }
        return options.isAreaEnabled(area);
    }
}
