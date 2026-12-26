/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.immersive;

/**
 * What sort of thing is being scaled, and therefore what scaling it may
 * receive. Classification is fail-safe: the generic kinds
 * ({@link #ENTITY}, {@link #BLOCK_ENTITY}) and {@link #PROTECTED_ENTITY}
 * receive no tick or render scaling at all. Only kinds the integrator has
 * explicitly allowlisted by choosing them here may scale, so a missed
 * exemption flag or a generic wiring loop cannot slow down a machine,
 * projectile, item, or player by accident.
 */
public enum SubjectKind {
    /** Unclassified entity. Never scaled; classify it before scaling. */
    ENTITY(false, false, false),
    /**
     * Explicitly allowlisted entity (ambient/passive mob proven safe to
     * update less often). May tick- and render-scale; never render-skipped
     * by distance alone.
     */
    SCALABLE_ENTITY(true, true, false),
    /**
     * Player, boss, projectile, primed TNT, item, XP orb, named/tamed/
     * trading entity, vehicle, or anything else whose timing is gameplay.
     * Never scaled.
     */
    PROTECTED_ENTITY(false, false, false),
    /** Unclassified or functional block entity (machine, hopper, ...). Never scaled. */
    BLOCK_ENTITY(false, false, false),
    /**
     * Explicitly allowlisted decorative block entity (sign text refresh,
     * banner, skull, ...). May tick- and render-scale; never render-skipped
     * by distance alone.
     */
    DECORATIVE_BLOCK_ENTITY(true, true, false),
    /** Particle. Render-scale only: its age/lifetime must tick every tick. */
    PARTICLE(false, true, true),
    /** Purely decorative ambient effect. Render-scale only, like particles. */
    AMBIENT(false, true, true);

    private final boolean mayTickScale;
    private final boolean mayRenderScale;
    private final boolean maySkipRenderAtExtreme;

    SubjectKind(boolean mayTickScale, boolean mayRenderScale, boolean maySkipRenderAtExtreme) {
        this.mayTickScale = mayTickScale;
        this.mayRenderScale = mayRenderScale;
        this.maySkipRenderAtExtreme = maySkipRenderAtExtreme;
    }

    /** True only for explicitly allowlisted kinds whose work may run less often. */
    public boolean mayTickScale() {
        return mayTickScale;
    }

    /** True only for kinds whose render budget may drop with distance. */
    public boolean mayRenderScale() {
        return mayRenderScale;
    }

    public boolean maySkipRenderAtExtreme() {
        return maySkipRenderAtExtreme;
    }
}
