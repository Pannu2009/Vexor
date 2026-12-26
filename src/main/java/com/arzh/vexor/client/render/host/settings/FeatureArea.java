package com.arzh.vexor.client.render.host.settings;

/**
 * The 18 feature areas that carry an on/off gate in the one config schema
 * ({@link UnifiedSettings}). One constant per module area in the tree, so
 * every optimisation can be switched off individually and falls back to
 * vanilla behaviour for that area only (fail-open per area, not all-or-
 * nothing).
 *
 * <p>Gate rules, enforced by construction and by the lane-1 tests:
 * <ul>
 *   <li>Quality presets (Fastest / Balanced / Best Video) never change any
 *       gate. Presets trade visual quality; gates decide whether a
 *       subsystem runs at all.</li>
 *   <li>Gameplay-changing throttles ({@link #gameplayThrottle()}) default
 *       OFF and are opt-in only. Nothing in the preset, catalog, or
 *       defaults path can turn one on; only an explicit user edit or an
 *       explicit config-file line can.</li>
 *   <li>Render-only reductions that change what the player sees beyond
 *       vanilla (entity distance cap) also default OFF, even though they
 *       do not change gameplay state.</li>
 * </ul>
 *
 * <p>{@link #id()} is the stable config-file suffix ({@code gate.<id>});
 * ids are own VEXOR names and must not be renamed once shipped, or saved
 * configs silently revert that gate to its default.
 */
public enum FeatureArea {

    /** Section meshing on bake workers (bake package). */
    SECTION_BAKE("section_bake", false, true),
    /** Visibility walk over sections (sight package). */
    SIGHT_WALK("sight_walk", false, true),
    /** CPU-side mesh cache (vault package). */
    MESH_VAULT("mesh_vault", false, true),
    /** Batched terrain drawing (draw package). */
    TERRAIN_DRAW("terrain_draw", false, true),
    /** Translucent quad re-sorting on camera move (blend package). */
    TRANSLUCENT_RESORT("translucent_resort", false, true),
    /** Model-to-quad conversion (model package). */
    MODEL_QUADS("model_quads", false, true),
    /** Per-face culling against neighbours (culling package). */
    FACE_CULLING("face_culling", false, true),
    /** Entity occlusion culling behind opaque geometry (culling). */
    ENTITY_OCCLUSION("entity_occlusion", false, true),
    /**
     * Size-scaled entity render-distance cap (extras). Render-only, but
     * hides entities vanilla would draw, so it defaults off and the cap
     * value itself also defaults to 0 = unlimited.
     */
    ENTITY_DISTANCE_CAP("entity_distance_cap", false, false),
    /** Batched text/glyph drawing (textbatch package). */
    TEXT_BATCH("text_batch", false, true),
    /**
     * Client density extras: particle budget, toast limiting, weather
     * density (extras package). The gate defaults on because every
     * sub-cap defaults to vanilla behaviour (unlimited / full density);
     * reductions happen only when the user sets a sub-cap.
     */
    CLIENT_EXTRAS("client_extras", false, true),
    /** Not keeping spawn chunks loaded. Gameplay throttle, opt-in. */
    SPAWN_CHUNK_UNLOAD("spawn_chunk_unload", true, false),
    /** Skipping distant entity ticks. Gameplay throttle, opt-in. */
    ENTITY_TICK_SKIP("entity_tick_skip", true, false),
    /** Skipping distant block-entity ticks. Gameplay throttle, opt-in. */
    BLOCK_ENTITY_TICK_SKIP("block_entity_tick_skip", true, false),
    /**
     * Logic throttles: goal scheduling, collision broadphase shortcuts,
     * tick-distance gating (logic package). Gameplay throttle, opt-in.
     */
    LOGIC_THROTTLES("logic_throttles", true, false),
    /** World field/noise memoisation (world package). */
    WORLD_FIELD_MEMO("world_field_memo", false, true),
    /** Memory pools / interning / bounded stores (memory package). */
    MEMORY_POOLS("memory_pools", false, true),
    /** Deferred startup work (startup package). */
    STARTUP_DEFERRAL("startup_deferral", false, true);

    private final String id;
    private final boolean gameplayThrottle;
    private final boolean defaultEnabled;

    FeatureArea(String id, boolean gameplayThrottle, boolean defaultEnabled) {
        this.id = id;
        this.gameplayThrottle = gameplayThrottle;
        this.defaultEnabled = defaultEnabled;
    }

    /** Stable config-file suffix: persisted as {@code gate.<id>}. */
    public String id() {
        return id;
    }

    /** True when enabling this area changes gameplay, not just pixels. */
    public boolean gameplayThrottle() {
        return gameplayThrottle;
    }

    /** Gate state on a fresh install / missing config key. */
    public boolean defaultEnabled() {
        return defaultEnabled;
    }

    /** Lookup by config id; null for unknown ids (caller preserves them). */
    public static FeatureArea byId(String id) {
        if (id == null) {
            return null;
        }
        for (FeatureArea area : values()) {
            if (area.id.equals(id)) {
                return area;
            }
        }
        return null;
    }
}
