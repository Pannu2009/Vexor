package com.arzh.vexor.feature.compat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure compatibility table: known-incompatible mod ids and the plain reason
 * for each. No Minecraft/NeoForge classes and no mod-list scanning here; an
 * adapter supplies the ids that are actually loaded and acts on the result.
 *
 * <p>Two severities, deliberately distinct so an overlap is never reported
 * as a hard conflict:
 * <ul>
 *   <li>{@link Severity#HARD} - the two mods must not run together. The
 *       caller disables the affected VEXOR subsystem (or fails loading with
 *       the plain reason) instead of letting both patch the same path.</li>
 *   <li>{@link Severity#FEATURE_OVERLAP} - both mods implement the same
 *       feature. They can coexist once the overlapping VEXOR feature is
 *       gated off; running both copies of that feature is the problem, not
 *       the other mod's presence.</li>
 * </ul>
 *
 * <p><b>Single source of truth:</b> this table. The loader metadata in
 * {@code neoforge.mods.toml} must declare exactly the {@link Severity#HARD}
 * ids here as {@code type="incompatible"} and must NOT declare the
 * {@link Severity#FEATURE_OVERLAP} ids (those are gated at runtime by the
 * boot adapter instead of blocking loading). {@code verifyJar} and the
 * unit tests both enforce that agreement, so the two cannot drift apart
 * silently again.
 *
 * <p>Only conflicts grounded in the project docs / currently implemented
 * VEXOR features are listed. A mod with a future parity row but no VEXOR
 * equivalent yet (tick, memory, worldgen, ...) is not declared incompatible
 * here just for existing; partial overlaps get a verdict one at a time when
 * the equivalent lands.
 */
public final class CompatLogic {

    public enum Severity { HARD, FEATURE_OVERLAP }

    /**
     * @param modId           loader mod id, lowercase
     * @param displayName     human name for logs/settings
     * @param severity        hard conflict vs single-feature overlap
     * @param affectedFeature VEXOR feature/subsystem that must be gated
     * @param reason          plain-language reason, safe to show the user
     */
    public record Incompatibility(String modId, String displayName, Severity severity,
                                  String affectedFeature, String reason) {}

    private static final List<Incompatibility> INCOMPATIBILITIES = List.of(
            // --- Hard: another renderer / shader pipeline owns rendering. ---
            new Incompatibility("sodium", "Sodium", Severity.HARD, "renderer",
                    "Sodium and VEXOR are not supported together in this build. VEXOR "
                            + "does not replace Sodium\u0027s renderer (no renderer replacement yet); "
                            + "remove one. This declaration is not a Sodium provides/impersonation claim."),
            new Incompatibility("embeddium", "Embeddium", Severity.HARD, "renderer",
                    "Embeddium and VEXOR are not supported together in this build; "
                            + "VEXOR has no renderer replacement yet. Remove one."),
            new Incompatibility("rubidium", "Rubidium", Severity.HARD, "renderer",
                    "Rubidium and VEXOR are not supported together in this build; "
                            + "VEXOR has no renderer replacement yet. Remove one."),
            new Incompatibility("optifine", "OptiFine", Severity.HARD, "renderer",
                    "OptiFine and VEXOR are not supported together in this build. Remove one."),
            new Incompatibility("iris", "Iris", Severity.HARD, "renderer",
                    "Iris needs a Sodium-family renderer; shaders are not supported "
                            + "with VEXOR in this build. Remove one."),
            new Incompatibility("oculus", "Oculus", Severity.HARD, "renderer",
                    "Oculus needs a Sodium-family renderer; shaders are not supported "
                            + "with VEXOR in this build. Remove one."),
            new Incompatibility("euphoria_patcher", "Euphoria Patches", Severity.HARD, "renderer",
                    "Euphoria Patches needs Iris shader packs; shaders are not supported "
                            + "with VEXOR in this build. Remove it with Iris."),
            new Incompatibility("reeses_sodium_options", "Reese's Sodium Options",
                    Severity.HARD, "renderer",
                    "Reese's Sodium Options only configures Sodium, which is not "
                            + "supported with VEXOR in this build. Remove it with Sodium."),
            new Incompatibility("sodium_extra", "Sodium Extra", Severity.HARD, "renderer",
                    "Sodium Extra is built on Sodium, which is not supported with "
                            + "VEXOR in this build. Remove it with Sodium."),
            new Incompatibility("chloride", "Chloride", Severity.HARD, "distance-culling",
                    "Chloride's distance tiers patch the same entity/block-entity render "
                            + "distance path as VEXOR's distance culling, with conflicting "
                            + "settings. Remove one."),
            // --- Hard: declared incompatible in the parity docs. ---
            new Incompatibility("saturn", "Saturn", Severity.HARD, "memory/startup",
                    "Saturn is declared incompatible: its memory/startup work overlaps "
                            + "VEXOR's and the upstream mod is no longer maintained. Remove it."),
            // --- Overlap: same feature implemented twice; gate VEXOR's copy. ---
            new Incompatibility("entityculling", "EntityCulling", Severity.FEATURE_OVERLAP,
                    "culling",
                    "EntityCulling and VEXOR both hide entities/block entities behind "
                            + "walls; running both cullers can hide things wrongly. "
                            + "VEXOR culling is disabled while it is present."),
            new Incompatibility("clumps", "Clumps", Severity.FEATURE_OVERLAP, "xp-merge",
                    "Clumps and VEXOR both merge XP orbs; running both can double-merge. "
                            + "VEXOR XP merging is disabled while it is present."),
            new Incompatibility("badoptimizations", "BadOptimizations",
                    Severity.FEATURE_OVERLAP, "skips",
                    "BadOptimizations and VEXOR both skip empty particles/toasts and "
                            + "similar no-ops; VEXOR's small skips are disabled while it "
                            + "is present (small skips, toast hide, particle cap gated)."));

    private static final Map<String, Incompatibility> BY_ID = index(INCOMPATIBILITIES);

    private CompatLogic() {}

    private static Map<String, Incompatibility> index(List<Incompatibility> entries) {
        Map<String, Incompatibility> map = new LinkedHashMap<>();
        for (Incompatibility entry : entries) {
            // A duplicate id would silently shadow a reason; fail fast instead.
            if (map.putIfAbsent(entry.modId(), entry) != null) {
                throw new IllegalStateException("duplicate incompatibility id: " + entry.modId());
            }
        }
        return Map.copyOf(map);
    }

    /** Every known incompatibility, in table order. Unmodifiable. */
    public static List<Incompatibility> all() {
        return INCOMPATIBILITIES;
    }

    /** Every known-incompatible mod id. Unmodifiable. */
    public static Set<String> incompatibleModIds() {
        return BY_ID.keySet();
    }

    /** Normalises a loader id for lookup; null/blank becomes null (no match). */
    public static String normalize(String modId) {
        if (modId == null) return null;
        String trimmed = modId.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** The incompatibility for one mod id, if VEXOR knows of one. */
    public static Optional<Incompatibility> lookup(String modId) {
        String id = normalize(modId);
        return id == null ? Optional.empty() : Optional.ofNullable(BY_ID.get(id));
    }

    /** True when the id is in the table at either severity. */
    public static boolean isIncompatible(String modId) {
        return lookup(modId).isPresent();
    }

    /** True only for a hard conflict; a feature overlap is not hard. */
    public static boolean isHardIncompatible(String modId) {
        return lookup(modId).map(e -> e.severity() == Severity.HARD).orElse(false);
    }

    /** Plain reason for one mod id, for logs/settings. Empty if compatible. */
    public static Optional<String> reasonFor(String modId) {
        return lookup(modId).map(Incompatibility::reason);
    }

    /**
     * All known incompatibilities among the loaded mod ids, in table order
     * (deterministic regardless of load order), each mod reported once.
     * Unknown ids, nulls and blanks are ignored; a null collection means no
     * conflicts. VEXOR's own id is never in the table, so it never matches.
     */
    public static List<Incompatibility> conflictsIn(Collection<String> presentModIds) {
        if (presentModIds == null || presentModIds.isEmpty()) return List.of();
        Set<String> present = new HashSet<>();
        for (String modId : presentModIds) {
            String id = normalize(modId);
            if (id != null) present.add(id);
        }
        List<Incompatibility> found = new ArrayList<>();
        for (Incompatibility entry : INCOMPATIBILITIES) {
            if (present.contains(entry.modId())) found.add(entry);
        }
        return List.copyOf(found);
    }

    /** Only the hard conflicts among the loaded mod ids, in table order. */
    public static List<Incompatibility> hardConflictsIn(Collection<String> presentModIds) {
        List<Incompatibility> hard = new ArrayList<>();
        for (Incompatibility entry : conflictsIn(presentModIds)) {
            if (entry.severity() == Severity.HARD) hard.add(entry);
        }
        return List.copyOf(hard);
    }

    /** True when any loaded mod hard-conflicts with VEXOR. */
    public static boolean hasHardConflict(Collection<String> presentModIds) {
        return !hardConflictsIn(presentModIds).isEmpty();
    }

    /** Ids the loader metadata must declare incompatible (HARD only). */
    public static Set<String> hardIncompatibleModIds() {
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (Incompatibility e : INCOMPATIBILITIES) {
            if (e.severity() == Severity.HARD) ids.add(e.modId());
        }
        return Set.copyOf(ids);
    }

    /** Ids gated at runtime, never loader-blocked (FEATURE_OVERLAP only). */
    public static Set<String> overlapModIds() {
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (Incompatibility e : INCOMPATIBILITIES) {
            if (e.severity() == Severity.FEATURE_OVERLAP) ids.add(e.modId());
        }
        return Set.copyOf(ids);
    }

    /**
     * VEXOR module ids that must be gated off while this mod is present.
     * Only FEATURE_OVERLAP entries gate modules; HARD entries are
     * loader-blocked, so by the time VEXOR code runs they are absent.
     */
    public static List<String> gatedModules(Incompatibility entry) {
        if (entry == null || entry.severity() != Severity.FEATURE_OVERLAP) return List.of();
        return switch (entry.modId()) {
            case "entityculling" -> List.of("entity-occlusion", "distance-culling", "extra-culling", "immersive-render");
            case "clumps" -> List.of("xp-orb-merge");
            case "badoptimizations" -> List.of("small-skips", "popups-weather", "particle-cap");
            default -> List.of();
        };
    }

    /** All VEXOR modules gated by the overlaps among the loaded mods. */
    public static Set<String> gatedModulesIn(Collection<String> presentModIds) {
        Set<String> gated = new java.util.LinkedHashSet<>();
        for (Incompatibility e : conflictsIn(presentModIds)) gated.addAll(gatedModules(e));
        return Set.copyOf(gated);
    }
}
