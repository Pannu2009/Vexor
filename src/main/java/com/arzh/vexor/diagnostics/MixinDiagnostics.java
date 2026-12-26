package com.arzh.vexor.diagnostics;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Mixin application diagnostics. VEXOR mixins are fail-soft
 * ({@code defaultRequire: 0}, {@code required: false}) so a changed vanilla
 * signature disables a feature instead of crashing — but fail-soft must not
 * be silent. Each mixin handler reports its first execution here through
 * a per-handler plain-boolean fast path, so after the first call there is
 * no synchronized set operation, hash or log on the hot path (log-once
 * and cost-once); anything
 * in {@link #EXPECTED} that never reports is listed as not-yet-observed in
 * the summary (log + {@code /vexor diagnostics}), so a silently skipped
 * mixin is visible instead of masquerading as a working feature.
 *
 * <p>Honest limit: "observed" means the handler ran at least once. A mixin
 * whose target method simply has not been called yet (for example the
 * tutorial hook before a tutorial starts) also shows as not-yet-observed;
 * that is reported as such, never as proven-broken. The experience-orb
 * accessor is marked when the XP merger first reads an orb count through
 * it. Pure Java, no logging here; see {@link MixinDiagnosticsLog}.
 */
public final class MixinDiagnostics {
    /** Every mixin in vexor.mixins.json, in config order. */
    public static final List<String> EXPECTED = List.of(
            "ExperienceOrbAccessor",
            "EntityRenderDispatcherMixin",
            "BlockEntityRenderDispatcherMixin",
            "ParticleEngineMixin",
            "AbstractClientPlayerMixin",
            "TutorialMixin",
            "ToastComponentMixin",
            "LevelRendererMixin");

    private static final Set<String> OBSERVED = new LinkedHashSet<>();

    private MixinDiagnostics() {}

    /** @return true only the first time this mixin is observed (log-once). */
    public static synchronized boolean markApplied(String mixinName) {
        if (mixinName == null || mixinName.isBlank()) return false;
        return OBSERVED.add(mixinName);
    }

    public static synchronized List<String> observed() {
        return List.copyOf(OBSERVED);
    }

    /** Expected mixins whose handler has not run yet, in config order. */
    public static synchronized List<String> notYetObserved() {
        List<String> missing = new ArrayList<>();
        for (String name : EXPECTED) {
            if (!OBSERVED.contains(name)) missing.add(name);
        }
        return missing;
    }

    public static synchronized String summaryLine() {
        List<String> missing = notYetObserved();
        return "VEXOR mixins observed " + (EXPECTED.size() - missing.size())
                + "/" + EXPECTED.size()
                + (missing.isEmpty() ? "" : " not-yet-observed=" + missing);
    }

    /** Test hook: forget all observations. */
    public static synchronized void resetForTests() {
        OBSERVED.clear();
    }
}
