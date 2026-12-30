package com.arzh.vexor.dynamicfix.annotation;

import java.util.Objects;

/**
 * Stability opt-in level. {@link #GA} is the conservative default;
 * {@link #BETA} additionally enables features that are not yet GA.
 */
public enum FeatureLevel {
    GA,
    BETA;

    /**
     * Whether selecting this level enables a feature requiring {@code required}:
     * GA enables only GA features, BETA enables both.
     */
    public boolean isAtLeast(FeatureLevel required) {
        Objects.requireNonNull(required);
        return this == BETA || required == GA;
    }
}
