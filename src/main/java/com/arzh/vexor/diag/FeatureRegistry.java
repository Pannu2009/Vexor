package com.arzh.vexor.diag;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Single source of truth for what VEXOR actually has, area by area.
 *
 * <p>Diagnostics only: this registry never enables, disables or calls a
 * feature. It records, for each of the 18 feature areas, the honest
 * implementation state, the gate that controls it, whether a quality
 * preset may touch that gate, and the fail-open behaviour when the gate
 * is off or tripped. The entrypoint logs {@link #diagnosticsLogLines()}
 * once at startup; the settings screen / overlay may render
 * {@link #snapshot()} on demand.
 *
 * <p>State meanings (no area may claim more than its evidence):
 * <ul>
 *   <li>{@code LIVE} - wired into a real game path and gateable there.
 *       Promotion to LIVE requires a non-blank evidence string naming
 *       the wiring (hook, adapter, boot check); see {@link #setState}.</li>
 *   <li>{@code PARTIAL} - own pure-logic core exists and is unit-tested,
 *       but no (or incomplete) Minecraft wiring reaches it yet.</li>
 *   <li>{@code MISSING} - no core and no wiring; the area is a known hole.</li>
 *   <li>{@code DEAD} - deliberately absent: no code, no mixins, no
 *       entrypoint. Vanilla behaviour runs. Immutable in this registry.</li>
 *   <li>{@code SKIPPED} - out of scope by instruction; nothing built,
 *       nothing removed. Kept outside the 18-area count.</li>
 * </ul>
 *
 * <p>Defaults below describe the tree as audited 2026-12-26: every
 * surviving area has a tested pure core (PARTIAL), the parallel-lighting
 * area is DEAD, and nothing is LIVE yet because terrain takeover is
 * forced to vanilla and the remaining adapters are unwired. As lanes
 * wire adapters in, the coordinator promotes areas one at a time with
 * evidence; the snapshot then stays truthful without code edits here.
 *
 * <p>Gameplay-changing throttles are {@link GateKind#OPT_IN_DEFAULT_OFF}
 * and {@code presetMayTouch == false}: a preset must never switch them
 * on. That rule is data here so preset code and tests can assert it.
 *
 * <p>Threading: all mutators and snapshot reads are synchronized; a
 * snapshot is an immutable copy safe to render from any thread.
 */
public final class FeatureRegistry {

    /** Honest implementation state of one feature area. */
    public enum State { LIVE, PARTIAL, MISSING, DEAD, SKIPPED }

    /** How the area's gate behaves before any user action. */
    public enum GateKind {
        /** One master switch; off means vanilla (renderer). */
        MASTER,
        /** On by default; failure or off means the unoptimised path. */
        DEFAULT_ON_FAIL_OPEN,
        /** Gameplay-changing throttle: off until the user opts in. */
        OPT_IN_DEFAULT_OFF,
        /** On, but defaults reproduce vanilla behaviour; reductions opt-in. */
        VANILLA_PRESERVING,
        /** Several sub-gates with different defaults; see the area note. */
        MIXED_GATES,
        /** Pure core exists but no gate reaches it yet (wiring gap). */
        UNGATED_CORE,
        /** Diagnostics only; watching never changes gameplay. */
        DIAGNOSTICS_ONLY,
        /** No gate exists because the area is dead or skipped. */
        NONE
    }

    /**
     * One feature area.
     *
     * @param id             stable kebab-case id, used in logs/config
     * @param displayName    own-words name for screen/log display
     * @param part           rebuild part this area came from (1..10)
     * @param state          honest state, see class javadoc
     * @param gateKind       gate behaviour
     * @param gateId         gate/config identifier a caller can look up,
     *                       or {@code "-"} when there is no gate
     * @param presetMayTouch true only if a quality preset may change the
     *                       gate; always false for opt-in throttles
     * @param failOpen       what happens with the gate off/tripped
     * @param evidence       what exists / what is missing, in one line
     */
    public record Area(String id, String displayName, int part, State state,
                       GateKind gateKind, String gateId, boolean presetMayTouch,
                       String failOpen, String evidence) {
        public Area {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(gateKind, "gateKind");
            Objects.requireNonNull(gateId, "gateId");
            Objects.requireNonNull(failOpen, "failOpen");
            Objects.requireNonNull(evidence, "evidence");
            if (id.isBlank()) throw new IllegalArgumentException("blank area id");
            if (gateKind == GateKind.OPT_IN_DEFAULT_OFF && presetMayTouch) {
                throw new IllegalArgumentException(
                        "opt-in throttle must stay out of presets: " + id);
            }
        }

        Area withState(State newState, String newEvidence) {
            return new Area(id, displayName, part, newState, gateKind, gateId,
                    presetMayTouch, failOpen, newEvidence);
        }
    }

    /** Immutable point-in-time view; safe to render/log anywhere. */
    public record Snapshot(List<Area> areas, List<Area> skipped,
                           Map<State, Integer> counts, List<String> trippedGates) {

        /** One-line startup summary, e.g. for the mod log. */
        public String logLine() {
            StringBuilder sb = new StringBuilder("VEXOR features: ");
            sb.append(areas.size()).append(" areas");
            for (State s : State.values()) {
                int n = counts.getOrDefault(s, 0);
                if (n > 0) sb.append(' ').append(s.name().toLowerCase()).append('=').append(n);
            }
            sb.append(" skipped=").append(skipped.size());
            if (!trippedGates.isEmpty()) {
                sb.append(" tripped=").append(String.join(",", trippedGates));
            }
            return sb.toString();
        }

        /** Multi-line table for a diagnostics dump / overlay page. */
        public String render() {
            StringBuilder sb = new StringBuilder(logLine()).append('\n');
            for (Area a : areas) appendArea(sb, a);
            for (Area a : skipped) appendArea(sb, a);
            return sb.toString();
        }

        private static void appendArea(StringBuilder sb, Area a) {
            sb.append(String.format("%-26s part=%-2d %-7s gate=%s/%s preset=%s | %s | %s%n",
                    a.id(), a.part(), a.state(), a.gateKind(),
                    a.gateId(), a.presetMayTouch() ? "yes" : "no",
                    a.failOpen(), a.evidence()));
        }
    }

    /** Id of the deliberately dead parallel-lighting area. */
    public static final String DEAD_LIGHTING_ID = "parallel-lighting";

    private final Map<String, Area> areas = new LinkedHashMap<>();
    private final Map<String, Area> skipped = new LinkedHashMap<>();
    private final Map<String, String> tripped = new LinkedHashMap<>();

    private FeatureRegistry(List<Area> areaList, List<Area> skippedList) {
        for (Area a : areaList) {
            if (a.state() == State.SKIPPED) {
                throw new IllegalArgumentException(
                        "skipped areas stay outside the 18: " + a.id());
            }
            if (areas.putIfAbsent(a.id(), a) != null) {
                throw new IllegalArgumentException("duplicate area id: " + a.id());
            }
        }
        for (Area a : skippedList) {
            if (a.state() != State.SKIPPED) {
                throw new IllegalArgumentException("not a skipped area: " + a.id());
            }
            if (areas.containsKey(a.id()) || skipped.putIfAbsent(a.id(), a) != null) {
                throw new IllegalArgumentException("duplicate area id: " + a.id());
            }
        }
    }

    /** Registry with the 18 areas as audited; see class javadoc. */
    public static FeatureRegistry defaults() {
        List<Area> list = new ArrayList<>(18);

        // Part 1 — parallel lighting: dead on purpose, vanilla lighting.
        list.add(new Area(DEAD_LIGHTING_ID, "Parallel lighting", 1, State.DEAD,
                GateKind.NONE, "-", false,
                "vanilla lighting",
                "absent: no code, no mixins, no entrypoint; removal proof in docs"));

        // Part 2 — world noise.
        list.add(new Area("world-noise", "World noise reuse", 2, State.PARTIAL,
                GateKind.DEFAULT_ON_FAIL_OPEN, "world.FieldGate", false,
                "direct noise evaluation",
                "pure core tested; no worldgen adapter; vanilla-value equivalence undecided"));

        // Part 3 — entity tick/render skipping (gameplay throttle).
        list.add(new Area("entity-tick-skip", "Entity tick/render skip", 3, State.PARTIAL,
                GateKind.OPT_IN_DEFAULT_OFF, "tick.SkipSettings.enabled", false,
                "every entity ticks and renders",
                "coordinator tested; no entity adapter, no occlusion input yet"));

        // Part 4 — text batching.
        list.add(new Area("text-batching", "Text/HUD batching", 4, State.PARTIAL,
                GateKind.DEFAULT_ON_FAIL_OPEN, "textbatch.BatchGate", false,
                "immediate per-quad text drawing",
                "batching core tested; MC adapter compile-unverified, no call sites"));

        // Part 5 — face-cover culling.
        list.add(new Area("face-cover-culling", "Face-cover culling", 5, State.PARTIAL,
                GateKind.DEFAULT_ON_FAIL_OPEN, "culling.CullGate", false,
                "every face drawn",
                "cover judge + coordinator tested; mesher does not consume it yet"));

        // Part 6 — memory/startup.
        list.add(new Area("memory-startup", "Memory dedup + deferred startup", 6, State.PARTIAL,
                GateKind.UNGATED_CORE, "-", false,
                "vanilla allocation and eager init",
                "pool/store/planner tested; no lifecycle or resource-reload hooks"));

        // Part 7 — game logic.
        list.add(new Area("game-logic", "Entity/goal/collision logic", 7, State.PARTIAL,
                GateKind.MIXED_GATES, "logic.LogicGate", false,
                "vanilla entity, goal and collision paths",
                "grid/scheduler/broadphase tested; tick-distance sub-gate opt-in, preset-excluded; no MC adapter"));

        // Part 8 — renderer + settings. Screen/overlay are entrypoint-wired,
        // terrain is forced vanilla, so the area as a whole is PARTIAL.
        list.add(new Area("terrain-renderer-settings", "Terrain renderer + video settings", 8,
                State.PARTIAL,
                GateKind.MASTER, "settings.enabled", true,
                "vanilla terrain rendering",
                "settings screen + overlay wired in entrypoint; terrain takeover forced vanilla, runtime NOT_RUN"));

        // Part 9 — five small pure-logic areas.
        list.add(new Area("state-key-interning", "State-key packing + interning", 9, State.PARTIAL,
                GateKind.UNGATED_CORE, "-", false,
                "vanilla state objects",
                "packer/intern pool tested; no block-state adapter"));
        list.add(new Area("xp-orb-merging", "XP orb merging", 9, State.PARTIAL,
                GateKind.UNGATED_CORE, "-", false,
                "orbs stay separate",
                "snapshot merger tested; entity write-back is adapter work"));
        list.add(new Area("recipe-index", "Recipe lookup index", 9, State.PARTIAL,
                GateKind.UNGATED_CORE, "-", false,
                "vanilla recipe scan",
                "index tested; signature bucketing and hookup are caller work"));
        list.add(new Area("ai-task-throttle", "AI task throttle", 9, State.PARTIAL,
                GateKind.OPT_IN_DEFAULT_OFF, "logic.TaskThrottle.enabled", false,
                "AI tasks evaluate every tick",
                "throttle tested, default off; no goal-system adapter"));
        list.add(new Area("leak-watch", "Leak watching", 9, State.PARTIAL,
                GateKind.DIAGNOSTICS_ONLY, "diag.LeakWatch.enabled", false,
                "no sampling, no gameplay effect either way",
                "growth tracker tested; sampling cadence/wiring absent"));

        // Part 10 — five own-equivalent areas.
        list.add(new Area("entity-occlusion-culling", "Entity occlusion/distance culling", 10,
                State.PARTIAL,
                GateKind.DEFAULT_ON_FAIL_OPEN, "extras.entityOcclusionCulling", false,
                "every entity drawn (probe error also draws)",
                "arbiter tested; no render hook, no raycast sampler impl"));
        list.add(new Area("misc-client-extras", "Particle/toast/weather density", 10, State.PARTIAL,
                GateKind.VANILLA_PRESERVING, "extras.extrasEnabled", false,
                "vanilla particle, toast and weather density",
                "policies tested; no particle/toast/weather hooks"));
        list.add(new Area("extra-video-settings", "Extra video settings", 10, State.PARTIAL,
                GateKind.VANILLA_PRESERVING, "extras.ClientExtrasSettings", false,
                "vanilla defaults",
                "settings holder tested; not yet in screen or persistence"));
        list.add(new Area("spawn-chunk-policy", "Spawn-chunk unload option", 10, State.PARTIAL,
                GateKind.OPT_IN_DEFAULT_OFF, "extras.keepSpawnChunksLoaded", false,
                "spawn chunks stay loaded (vanilla)",
                "pure keep/unload decision tested; no server chunk wiring"));
        list.add(new Area("entity-render-distance", "Entity render distance cap", 10, State.PARTIAL,
                GateKind.OPT_IN_DEFAULT_OFF, "extras.entityRenderDistance", false,
                "unlimited entity render distance (vanilla)",
                "size-scaled cap tested, default off; no render hook"));

        // Skipped by instruction: outside the 18, nothing built or removed.
        List<Area> skippedList = List.of(new Area(
                "saturn", "Saturn (skipped by instruction)", 10, State.SKIPPED,
                GateKind.NONE, "-", false,
                "vanilla behaviour, untouched",
                "skipped by instruction: no behaviour implemented, no code"));

        return new FeatureRegistry(list, skippedList);
    }

    /** The 18 areas, in registry order. Unmodifiable copy. */
    public synchronized List<Area> areas() {
        return List.copyOf(areas.values());
    }

    /** Skipped areas (not counted in the 18). Unmodifiable copy. */
    public synchronized List<Area> skippedAreas() {
        return List.copyOf(skipped.values());
    }

    /** Area by id, including skipped; null when unknown. */
    public synchronized Area byId(String id) {
        Area a = areas.get(id);
        return a != null ? a : skipped.get(id);
    }

    /**
     * Move an area to a new state with fresh evidence. LIVE requires
     * evidence naming the wiring; DEAD and SKIPPED areas are immutable
     * (reviving one is a new design decision, not a registry edit).
     */
    public synchronized void setState(String id, State newState, String evidence) {
        Objects.requireNonNull(newState, "newState");
        if (evidence == null || evidence.isBlank()) {
            throw new IllegalArgumentException("state change needs evidence: " + id);
        }
        Area current = areas.get(id);
        if (current == null) {
            throw new IllegalArgumentException(
                    skipped.containsKey(id)
                            ? "skipped area is immutable: " + id
                            : "unknown area: " + id);
        }
        if (current.state() == State.DEAD) {
            throw new IllegalArgumentException("dead area is immutable: " + id);
        }
        if (newState == State.DEAD || newState == State.SKIPPED) {
            throw new IllegalArgumentException(
                    "use a design decision, not setState, for " + newState + ": " + id);
        }
        areas.put(id, current.withState(newState, evidence.strip()));
    }

    /** Record that an area's gate tripped (fail-open latched off). */
    public synchronized void markGateTripped(String id, String reason) {
        if (!areas.containsKey(id)) {
            throw new IllegalArgumentException("unknown area: " + id);
        }
        tripped.put(id, reason == null ? "" : reason.strip());
    }

    /** Clear a tripped mark after the gate is explicitly reset. */
    public synchronized void clearGateTripped(String id) {
        tripped.remove(id);
    }

    /** Immutable diagnostics snapshot of areas, skipped and tripped gates. */
    public synchronized Snapshot snapshot() {
        Map<State, Integer> counts = new EnumMap<>(State.class);
        for (Area a : areas.values()) counts.merge(a.state(), 1, Integer::sum);
        List<String> trippedIds = new ArrayList<>();
        tripped.forEach((id, reason) ->
                trippedIds.add(reason.isEmpty() ? id : id + "(" + reason + ")"));
        return new Snapshot(List.copyOf(areas.values()),
                List.copyOf(skipped.values()),
                Map.copyOf(counts), List.copyOf(trippedIds));
    }

    /**
     * Startup log lines for the entrypoint, in order: the one-line
     * summary, the dead-lighting line, and the skipped line. Logging
     * these verbatim keeps the log honest about what is not running.
     */
    public List<String> diagnosticsLogLines() {
        return List.of(snapshot().logLine(), deadLightingLogLine(), skippedLogLine());
    }

    /** Dead-lighting line: absent engine, vanilla lighting, no revival. */
    public String deadLightingLogLine() {
        return "VEXOR lighting: parallel-lighting engine absent/dead "
                + "(no code, no mixins, no entrypoint); vanilla lighting";
    }

    /** Skipped-area line: out of scope by instruction. */
    public String skippedLogLine() {
        return "VEXOR skipped: saturn skipped by instruction "
                + "(no behaviour implemented); vanilla behaviour untouched";
    }
}
