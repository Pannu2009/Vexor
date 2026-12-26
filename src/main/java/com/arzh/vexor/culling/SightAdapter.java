package com.arzh.vexor.culling;

import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Adapts sight-module output (the set/predicate of visible sections) to
 * {@link SectionVisibility} without the coordinator depending on client
 * render types. A truncated sight walk means unvisited sections are
 * UNKNOWN, not HIDDEN — truncation must never hide geometry.
 */
public final class SightAdapter {

    private SightAdapter() {
    }

    public static <S> SectionVisibility fromVisibleSet(Set<S> visible, S section,
                                                       boolean walkTruncated) {
        Objects.requireNonNull(visible, "visible");
        if (visible.contains(section)) {
            return SectionVisibility.VISIBLE;
        }
        return walkTruncated ? SectionVisibility.UNKNOWN : SectionVisibility.HIDDEN;
    }

    public static <S> SectionVisibility fromPredicate(Predicate<S> isVisible, S section,
                                                      boolean walkTruncated) {
        Objects.requireNonNull(isVisible, "isVisible");
        if (isVisible.test(section)) {
            return SectionVisibility.VISIBLE;
        }
        return walkTruncated ? SectionVisibility.UNKNOWN : SectionVisibility.HIDDEN;
    }
}
