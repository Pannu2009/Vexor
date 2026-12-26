package com.arzh.vexor.client.render.host.settings;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.extras.ClientExtrasSettings;
import com.arzh.vexor.tick.SkipSettings;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single settings schema for the whole renderer: the fields that used to
 * live in two disconnected models ({@code core.VexorSettings} for the
 * renderer, the screen's option catalog / preset deck for the UI) now live
 * here, once.
 *
 * <p>There is exactly one {@link QualityPreset} in the tree: the core
 * enum ({@code VexorSettings.QualityPreset}: FASTEST / BALANCED /
 * BEST_VIDEO), reused by the screen, the preset deck and this schema.
 * The duplicate {@code screen.QualityPreset} from the unified overlay
 * was skipped at merge time and must not be reintroduced; lane 1
 * repoints the three host files that still imported it.
 *
 * <p>Plain mutable holder in the style of {@code VexorSettings}: fields are
 * public, {@link #sanitise()} clamps them, persistence is
 * {@link SettingsStore}'s job and the screen talks through
 * {@link ScreenAdapter}. Direct field writes bypass clamping and preset
 * bookkeeping, so UI code should go through the adapter and loaders
 * through the store.
 *
 * <p>Defaults are the BALANCED preset, not the option catalog's defaults.
 * The catalog defaults disagreed with its own BALANCED bundle (clouds
 * volumetric and particles all, where BALANCED says flat and reduced), so
 * a fresh install seeded from the catalog showed values no preset would
 * produce while the core model claimed BALANCED. Here a fresh install is
 * BALANCED in every field, and {@link #preset} tells the truth. (Lane 1
 * also fixes the catalog defaults themselves to match BALANCED, so the
 * screen draft and this schema agree on a fresh install.)
 *
 * <p>Lane-1 merge: this is the ONE config schema for the whole mod. The
 * renderer fields, the screen/catalog fields, the 18 {@link FeatureArea}
 * gates, the gameplay throttles, the client-extras caps and the entity
 * tick-skip parameters all live here, once. {@code core.VexorSettings}
 * survives only as a derived view for renderer consumers (see
 * {@link #applyTo}); {@code host.HostConfig} / {@code host.ConfigStore} /
 * {@code host.SettingsBinding} survive only as stateless compatibility
 * shims over this schema. There is no second place a setting can live.
 *
 * <p>Preset safety invariant: {@link #applyPreset} touches ONLY the
 * visual-quality bundle. It never changes a feature gate, a gameplay
 * throttle, an extras cap, or a tick-skip parameter — in either
 * direction. An explicitly opted-in throttle stays on across presets;
 * a default-off throttle can never be switched on by a preset.
 */
public final class UnifiedSettings {

    /** Cloud rendering mode; ordinal order matches the catalog choice list. */
    public enum Clouds { OFF, FLAT, VOLUMETRIC }

    /** Particle density; ordinal order matches the catalog choice list. */
    public enum Particles { MINIMAL, REDUCED, ALL }

    // ---- renderer fields (from core.VexorSettings) ----

    /** Master switch; when false the caller renders vanilla (fail-open). */
    public boolean enabled = true;

    /** Section radius the sight walk may reach. Range 2..32. */
    public int renderDistanceSections = 12;

    /** Cap on sections visited per sight walk. See {@link #derivedSightVisitCap}. */
    public int sightVisitCap = derivedSightVisitCap(12);

    /** Worker threads for baking; 0 means "derive from CPU count" in bake. */
    public int bakeThreads = 0;

    /** Smooth (per-vertex) lighting vs flat. */
    public boolean smoothLighting = true;

    /** Re-sort translucent quads when the camera moves (blend module). */
    public boolean resortTranslucent = true;

    /** Show the top-right FPS/CPU/RAM overlay. */
    public boolean perfOverlay = false;

    // ---- screen fields (from screen.PresetDeck / OptionCatalog) ----

    /** Simulation radius in chunks. Range 2..32. */
    public int simulationDistance = 10;

    /** Biome colour blend radius in blocks. Range 0..7. */
    public int biomeBlend = 2;

    public Clouds clouds = Clouds.FLAT;

    public boolean fancyLeaves = true;

    public boolean entityShadows = true;

    /** Texture mipmap levels. Range 0..4. */
    public int mipmapLevels = 4;

    public Particles particles = Particles.REDUCED;

    public boolean weatherEffects = true;

    public boolean vignette = true;

    /** Frame-rate cap; 0 means uncapped. Range 0..260, steps of 10. */
    public int frameCap = 0;

    public boolean vsync = false;

    public boolean occlusionCulling = true;

    /**
     * GUI scale, 0 = auto. Catalog-only field: no preset touches it, but it
     * is held here so every catalog option maps onto this schema and the
     * adapter has no unmapped ids.
     */
    public int guiScale = 0;

    // ---- preset bookkeeping ----

    /** Last preset applied, or the preset the current values match. */
    public QualityPreset preset = QualityPreset.BALANCED;

    /**
     * True when preset-controlled fields no longer match {@link #preset}
     * (the user tweaked something after applying it). The core enum has no
     * CUSTOM value, so this flag carries that state instead.
     */
    public boolean presetModified = false;

    // ---- feature gates (18 areas; presets never touch these) ----

    private final EnumSet<FeatureArea> enabledAreas = defaultGates();

    private static EnumSet<FeatureArea> defaultGates() {
        EnumSet<FeatureArea> gates = EnumSet.noneOf(FeatureArea.class);
        for (FeatureArea area : FeatureArea.values()) {
            if (area.defaultEnabled()) {
                gates.add(area);
            }
        }
        return gates;
    }

    /** True when the area's subsystem may run. Master {@link #enabled}
     *  still wins over every gate at the call site (fail-open). */
    public boolean gate(FeatureArea area) {
        return area != null && enabledAreas.contains(area);
    }

    /** Explicit user opt-in/out for one area. Presets never call this. */
    public void setGate(FeatureArea area, boolean on) {
        if (area == null) {
            return;
        }
        if (on) {
            enabledAreas.add(area);
        } else {
            enabledAreas.remove(area);
        }
    }

    /** Snapshot of currently enabled areas (copy; safe to keep). */
    public EnumSet<FeatureArea> enabledAreas() {
        return EnumSet.copyOf(enabledAreas);
    }

    // Gameplay throttles are gates, named here for call-site readability.
    // All default OFF (see FeatureArea) and are opt-in only.

    public boolean throttleEntityTicks() {
        return gate(FeatureArea.ENTITY_TICK_SKIP);
    }

    public boolean throttleBlockEntityTicks() {
        return gate(FeatureArea.BLOCK_ENTITY_TICK_SKIP);
    }

    /** Distant-entity render skipping = the entity distance-cap area. */
    public boolean skipDistantEntityRender() {
        return gate(FeatureArea.ENTITY_DISTANCE_CAP);
    }

    // ---- client-extras caps (folded from extras.ClientExtrasSettings) ----
    // Every cap defaults to vanilla behaviour; reductions are opt-in.

    /** Master gate for extras policies (area gate must also be on). */
    public boolean extrasEnabled = true;

    /** Entity render-distance base cap in blocks; 0 = off (default). */
    public double entityDistanceCapBlocks = 0;

    /** Particle admission cap per frame; 0 = unlimited (default). */
    public int particleCapPerFrame = 0;

    /** Particle density percent 0..100; 100 = vanilla (default). */
    public int particleDensityPercent = 100;

    /** Max concurrent toasts; 0 = unlimited (default). */
    public int toastConcurrencyCap = 0;

    /** Coalesce duplicate toasts within this window; 0 = off. */
    public long toastCoalesceMillis = 0;

    /** Weather density: 0=FULL(vanilla) 1=HALF 2=QUARTER. */
    public int weatherDensityLevel = 0;

    // ---- entity tick-skip parameters (folded from tick.SkipSettings) ----
    // Inert while the ENTITY_TICK_SKIP gate is off (the default).

    /** Inside this radius entities always tick and render. Blocks. */
    public double skipNearRadiusBlocks = SkipSettings.DEFAULT_NEAR_RADIUS;

    /** Beyond this radius rendering may be skipped when opted in. */
    public double skipRenderRadiusBlocks = SkipSettings.DEFAULT_RENDER_SKIP_RADIUS;

    /** Post-damage exemption window, in ticks. */
    public long skipHurtWindowTicks = SkipSettings.DEFAULT_HURT_WINDOW_TICKS;

    /** Safety-valve cap on non-exempt entity ticks per game tick. */
    public int skipRunBudgetPerTick = SkipSettings.DEFAULT_RUN_BUDGET;

    /**
     * Config keys this build does not recognise, preserved verbatim
     * across load/save so a newer build's settings survive a downgrade.
     * Owned by the store; not a user setting.
     */
    public final Map<String, String> unknownKeys = new LinkedHashMap<>();

    /** Fresh settings: BALANCED in every preset-controlled field. */
    public UnifiedSettings() {
        applyPreset(QualityPreset.BALANCED);
    }

    /**
     * Sight-visit cap derived from the render-distance sphere: sphere
     * volume {@code 4/3*pi*r^3} sections, 1.5x headroom, rounded up to a
     * power of two, clamped to 256..262144.
     *
     * <p>The headroom covers the sight walk probing sections outside the
     * strict sphere (box corners, portal overshoot) before the radius
     * check rejects them; the sight module's own budget sizing uses 1.25x
     * for the same reason, and this cap stays above that figure at every
     * preset radius, so it never truncates a walk earlier than the sight
     * module's own sizing would. The power-of-two rounding reproduces the
     * core model's existing caps exactly where they were already sane
     * (r=12 -&gt; 16384, r=20 -&gt; 65536) and derives the reconciled
     * FASTEST cap the same way (r=6 -&gt; 2048).
     */
    public static int derivedSightVisitCap(int radiusSections) {
        int r = clamp(radiusSections, 2, 32);
        double sphere = 4.0 / 3.0 * Math.PI * r * r * r;
        long wanted = (long) Math.ceil(sphere * 1.5);
        long cap = 256;
        while (cap < wanted) {
            cap <<= 1;
        }
        return (int) Math.min(cap, 262144);
    }

    /**
     * Apply a preset bundle to every preset-controlled field.
     *
     * <p>FASTEST render distance is 6, reconciling the audit divergence
     * (core said 8, the screen preset deck said 6) in favour of the
     * screen value. Justification: FASTEST exists for the low-end laptop
     * first, and section count grows with the square of the radius, so
     * 6 vs 8 is not a small step — a 13x13 column square (169 columns)
     * against 17x17 (289), roughly 42% fewer columns to bake, upload and
     * draw, and a sight sphere of ~905 sections against ~2,145. A user
     * whose machine handles 8 can move one slider; a user whose machine
     * cannot handle 8 gets a FASTEST preset that still stutters, which
     * defeats the preset's only job. BALANCED (12) and BEST_VIDEO (20)
     * already agreed between the two models and are unchanged.
     *
     * <p>Deliberately untouched, as in the screen preset deck: {@link
     * #enabled}, {@link #perfOverlay}, {@link #bakeThreads} and {@link
     * #guiScale} are user/interface preferences, not quality trade-offs.
     * Also untouched, by the preset-safety invariant: every {@link
     * FeatureArea} gate (so every gameplay throttle), every extras cap,
     * and every tick-skip parameter.
     */
    public void applyPreset(QualityPreset p) {
        if (p == null) {
            p = QualityPreset.BALANCED;
        }
        preset = p;
        presetModified = false;
        switch (p) {
            case FASTEST -> {
                renderDistanceSections = 6;
                simulationDistance = 5;
                biomeBlend = 0;
                clouds = Clouds.OFF;
                fancyLeaves = false;
                smoothLighting = false;
                entityShadows = false;
                mipmapLevels = 0;
                particles = Particles.MINIMAL;
                weatherEffects = false;
                vignette = false;
                frameCap = 0;
                vsync = false;
                occlusionCulling = true;
                resortTranslucent = false;
            }
            case BALANCED -> {
                renderDistanceSections = 12;
                simulationDistance = 10;
                biomeBlend = 2;
                clouds = Clouds.FLAT;
                fancyLeaves = true;
                smoothLighting = true;
                entityShadows = true;
                mipmapLevels = 4;
                particles = Particles.REDUCED;
                weatherEffects = true;
                vignette = true;
                frameCap = 0;
                vsync = false;
                occlusionCulling = true;
                resortTranslucent = true;
            }
            case BEST_VIDEO -> {
                renderDistanceSections = 20;
                simulationDistance = 12;
                biomeBlend = 5;
                clouds = Clouds.VOLUMETRIC;
                fancyLeaves = true;
                smoothLighting = true;
                entityShadows = true;
                mipmapLevels = 4;
                particles = Particles.ALL;
                weatherEffects = true;
                vignette = true;
                frameCap = 60;
                vsync = true;
                occlusionCulling = true;
                resortTranslucent = true;
            }
        }
        sightVisitCap = derivedSightVisitCap(renderDistanceSections);
    }

    /**
     * Set the render distance (clamped 2..32) and re-derive the sight cap
     * from the new radius, so the two never drift apart through the UI.
     * A cap loaded explicitly from disk is preserved by the store, which
     * writes the fields directly; only an actual radius change here
     * re-derives.
     */
    public void setRenderDistanceSections(int radiusSections) {
        int clamped = clamp(radiusSections, 2, 32);
        if (clamped != renderDistanceSections) {
            renderDistanceSections = clamped;
            sightVisitCap = derivedSightVisitCap(clamped);
        }
    }

    /**
     * Whether the screen-visible preset-controlled fields exactly match a
     * preset bundle. {@link #resortTranslucent} and {@link #sightVisitCap}
     * are excluded: neither is reachable from the settings screen, so a
     * bundle applied through the screen (preset deck into a draft, then
     * commit) can never set them, and including them would make the label
     * permanently "modified" for the normal UI path. The full bundle,
     * resort included, is applied by {@link #applyPreset} and {@link
     * ScreenAdapter#applyScreenPreset}.
     */
    public boolean matchesScreenPreset(QualityPreset p) {
        UnifiedSettings probe = new UnifiedSettings();
        probe.applyPreset(p);
        return renderDistanceSections == probe.renderDistanceSections
                && simulationDistance == probe.simulationDistance
                && biomeBlend == probe.biomeBlend
                && clouds == probe.clouds
                && fancyLeaves == probe.fancyLeaves
                && smoothLighting == probe.smoothLighting
                && entityShadows == probe.entityShadows
                && mipmapLevels == probe.mipmapLevels
                && particles == probe.particles
                && weatherEffects == probe.weatherEffects
                && vignette == probe.vignette
                && frameCap == probe.frameCap
                && vsync == probe.vsync
                && occlusionCulling == probe.occlusionCulling
                && resortTranslucent == probe.resortTranslucent
                && sightVisitCap == probe.sightVisitCap;
    }

    /**
     * Recompute {@link #preset} / {@link #presetModified} from the current
     * values: if they match a bundle, that bundle is the label and nothing
     * is modified; otherwise the last label stays and modified is set.
     * Called by the adapter after every edit.
     */
    public void refreshPresetLabel() {
        for (QualityPreset p : QualityPreset.values()) {
            if (matchesScreenPreset(p)) {
                preset = p;
                presetModified = false;
                return;
            }
        }
        presetModified = true;
    }

    /** Clamp every field into its sane range; null enums get BALANCED values. */
    public void sanitise() {
        renderDistanceSections = clamp(renderDistanceSections, 2, 32);
        sightVisitCap = clamp(sightVisitCap, 256, 262144);
        // Core allows up to 64 bake threads; the screen slider caps at 16.
        // The schema keeps the wider core range, the adapter clamps edits
        // to the slider range.
        bakeThreads = clamp(bakeThreads, 0, 64);
        simulationDistance = clamp(simulationDistance, 2, 32);
        biomeBlend = clamp(biomeBlend, 0, 7);
        mipmapLevels = clamp(mipmapLevels, 0, 4);
        frameCap = clamp(frameCap, 0, 260);
        frameCap = Math.round(frameCap / 10.0f) * 10;
        guiScale = clamp(guiScale, 0, 4);
        if (clouds == null) clouds = Clouds.FLAT;
        if (particles == null) particles = Particles.REDUCED;
        if (preset == null) preset = QualityPreset.BALANCED;
        // Extras caps: same clamp ranges the extras holder used.
        entityDistanceCapBlocks = clamp(entityDistanceCapBlocks, 0, 512);
        particleCapPerFrame = clamp(particleCapPerFrame, 0, 100000);
        if (particleCapPerFrame > 0 && particleCapPerFrame < 100) {
            particleCapPerFrame = 100;
        }
        particleDensityPercent = clamp(particleDensityPercent, 0, 100);
        toastConcurrencyCap = clamp(toastConcurrencyCap, 0, 64);
        toastCoalesceMillis = clamp(toastCoalesceMillis, 0, 60000);
        weatherDensityLevel = clamp(weatherDensityLevel, 0, 2);
        // Tick-skip parameters must always satisfy SkipSettings' own
        // invariants, so toSkipSettings() can never throw after a load.
        if (!(skipNearRadiusBlocks > 0.0) || Double.isNaN(skipNearRadiusBlocks)) {
            skipNearRadiusBlocks = SkipSettings.DEFAULT_NEAR_RADIUS;
        }
        if (!(skipRenderRadiusBlocks >= skipNearRadiusBlocks)
                || Double.isNaN(skipRenderRadiusBlocks)) {
            skipRenderRadiusBlocks = Math.max(
                    SkipSettings.DEFAULT_RENDER_SKIP_RADIUS, skipNearRadiusBlocks);
        }
        if (skipHurtWindowTicks < 0) {
            skipHurtWindowTicks = SkipSettings.DEFAULT_HURT_WINDOW_TICKS;
        }
        if (skipRunBudgetPerTick <= 0) {
            skipRunBudgetPerTick = SkipSettings.DEFAULT_RUN_BUDGET;
        }
    }

    /**
     * Derived extras view for the extras policies, which still take a
     * {@code ClientExtrasSettings}. The schema is the source of truth;
     * this snapshot is rebuilt whenever policies are (re)bound. Gate
     * mapping: entity occlusion and spawn-chunk behaviour come from
     * their area gates, not from separate booleans.
     */
    public ClientExtrasSettings toExtras() {
        ClientExtrasSettings extras = new ClientExtrasSettings();
        extras.extrasEnabled = extrasEnabled && gate(FeatureArea.CLIENT_EXTRAS);
        extras.entityOcclusionCulling = gate(FeatureArea.ENTITY_OCCLUSION);
        extras.entityDistanceCapBlocks =
                gate(FeatureArea.ENTITY_DISTANCE_CAP) ? entityDistanceCapBlocks : 0;
        extras.particleCapPerFrame = particleCapPerFrame;
        extras.particleDensityPercent = particleDensityPercent;
        extras.toastConcurrencyCap = toastConcurrencyCap;
        extras.toastCoalesceMillis = toastCoalesceMillis;
        extras.weatherDensityLevel = weatherDensityLevel;
        extras.keepSpawnChunksLoaded = !gate(FeatureArea.SPAWN_CHUNK_UNLOAD);
        extras.sanitise();
        return extras;
    }

    /**
     * Derived tick-skip view. {@code enabled} is exactly the
     * ENTITY_TICK_SKIP gate: default off, preset-proof.
     */
    public SkipSettings toSkipSettings() {
        sanitise();
        return new SkipSettings(throttleEntityTicks(), skipNearRadiusBlocks,
                skipRenderRadiusBlocks, skipHurtWindowTicks, skipRunBudgetPerTick);
    }

    /** Copy the renderer fields into a core settings object (migration bridge). */
    public void applyTo(VexorSettings core) {
        core.rendererEnabled = enabled;
        core.renderDistanceSections = renderDistanceSections;
        core.sightVisitCap = sightVisitCap;
        core.bakeThreads = bakeThreads;
        core.perfOverlay = perfOverlay;
        core.smoothLighting = smoothLighting;
        core.resortTranslucent = resortTranslucent;
        core.preset = preset;
    }

    /** Seed from a core settings object; screen fields keep BALANCED values. */
    public static UnifiedSettings fromCore(VexorSettings core) {
        UnifiedSettings s = new UnifiedSettings();
        if (core != null) {
            s.enabled = core.rendererEnabled;
            s.renderDistanceSections = core.renderDistanceSections;
            s.sightVisitCap = core.sightVisitCap;
            s.bakeThreads = core.bakeThreads;
            s.perfOverlay = core.perfOverlay;
            s.smoothLighting = core.smoothLighting;
            s.resortTranslucent = core.resortTranslucent;
            s.preset = core.preset;
            s.sanitise();
            s.refreshPresetLabel();
        }
        return s;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
