/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

import java.util.Objects;

/**
 * One thing being considered for scaling, described in game-agnostic terms.
 * The integrator fills this in from real game objects; classification
 * (what counts as exempt etc.) is the integrator's responsibility — see
 * INTEGRATION.md for the required exemption list. The kind itself is also
 * a guard: only explicitly allowlisted kinds scale at all
 * (see {@link SubjectKind}).
 *
 * @param id              stable id, distinct per subject, used for tick
 *                        staggering and tracker keying. Entity ids and
 *                        packed block positions are both fine (the policy
 *                        mixes the id before phasing, so packed positions
 *                        sharing a Y level still spread across ticks).
 *                        A constant id for many subjects is not fine: they
 *                        would share one phase and one tracker entry.
 *                        Subjects with no natural id (particles) need a
 *                        synthesised distinct id, e.g. from a spawn
 *                        sequence number.
 * @param kind            subject category; generic kinds never scale
 * @param distanceSquared squared distance to the reference point, in blocks^2
 * @param exempt          never scale this subject (player, boss, vehicle, machine, ...)
 * @param targeted        player is looking at / interacting with it right now
 * @param recentlyActive  recently damaged, in combat, moved by redstone, etc.
 * @param visible         false if already known not visible (occlusion/frustum);
 *                        only affects the render tier, never the tick decision
 */
public record Subject(
        long id,
        SubjectKind kind,
        double distanceSquared,
        boolean exempt,
        boolean targeted,
        boolean recentlyActive,
        boolean visible) {

    public Subject {
        Objects.requireNonNull(kind, "kind");
    }

    /**
     * Unclassified visible subject. Defaults are fail-safe: {@code exempt}
     * is true, so this convenience factory can never make a subject
     * scalable. To scale a subject, classify it first (allowlisted kind,
     * exemption list checked) and use the canonical constructor with
     * {@code exempt=false} stated explicitly.
     */
    public static Subject of(long id, SubjectKind kind, double distanceSquared) {
        return new Subject(id, kind, distanceSquared, true, false, false, true);
    }

    /** Any override flag forces full-rate ticking (render still skips if invisible). */
    public boolean hasOverride() {
        return exempt || targeted || recentlyActive;
    }
}
