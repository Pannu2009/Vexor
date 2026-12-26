package com.arzh.vexor.client.render.extras;


/**
 * Wiring gate around {@link SpawnChunkPolicy}: the stateful seam a
 * platform adapter consults before letting spawn chunks unload.
 *
 * <p>Original VEXOR code. No Minecraft/NeoForge types and no chunk/ticket
 * calls: the adapter supplies plain booleans (via {@link Probe} or
 * directly) and acts on the returned {@link Decision}. Actually releasing
 * spawn-chunk tickets is platform/server wiring, not done here.
 *
 * <p>Safety contract — every layer defaults to vanilla (keep loaded):
 * <ol>
 *   <li><b>Gate default off.</b> A fresh gate never allows unloading;
 *       {@link #setGateEnabled(boolean)} is an explicit opt-in on top of
 *       the settings opt-in.</li>
 *   <li><b>Settings opt-in required.</b> {@code extrasEnabled} must be on
 *       and {@code keepSpawnChunksLoaded} must be off (its default is on
 *       = vanilla). Null settings fail open to keep-loaded.</li>
 *   <li><b>Players guard.</b> While players are online the chunks stay
 *       loaded unless the caller explicitly asserts
 *       {@code allowUnloadWithPlayers} for that call.</li>
 *   <li><b>Grace period.</b> After the gate is enabled, after a world
 *       load, and after the last player leaves, unloading is held for
 *       {@code graceTicks} ticks so join/load transients and quick
 *       rejoins never thrash chunk loading.</li>
 *   <li><b>Fail-open.</b> A {@link Probe} that throws, or any unexpected
 *       state, yields keep-loaded and is counted; repeated probe failures
 *       latch the gate off for the session (manual re-enable re-arms).</li>
 * </ol>
 *
 * <p>Not thread-safe by design: call from the server/world tick thread.
 */
public final class SpawnChunkGate {

    /** Probe failures in a row before the gate latches off. */
    public static final int MAX_CONSECUTIVE_PROBE_FAILURES = 3;
    /** Default grace: 200 ticks = 10s at 20 tps, long enough to cover a
     *  join/rejoin transient, short enough to still save idle memory. */
    public static final long DEFAULT_GRACE_TICKS = 200L;

    /** Why a decision came out the way it did; for logs and counters. */
    public enum Reason {
        NOT_SPAWN_CHUNK,     // policy does not apply; vanilla rules decide
        GATE_OFF,            // gate not explicitly enabled (default)
        SETTINGS_VANILLA,    // extras off or keepSpawnChunksLoaded on
        PLAYERS_ONLINE,      // players present, no explicit override
        GRACE_PERIOD,        // inside post-load / post-leave grace
        PROBE_FAILURE,       // probe threw: fail open
        LATCHED_OFF,         // too many probe failures this session
        UNLOAD_ALLOWED       // every layer opted in and guards passed
    }

    /** Decision for one chunk/query. keepLoaded=true is the safe side. */
    public record Decision(boolean keepLoaded, Reason reason) {
        static Decision keep(Reason r) { return new Decision(true, r); }
    }

    /** Immutable counters snapshot; render() is for logs/overlay text. */
    public record Counters(boolean gateEnabled, boolean latchedOff,
                           long decisions, long unloadAllowed,
                           long keptGateOff, long keptSettingsVanilla,
                           long keptPlayersOnline, long keptGrace,
                           long notSpawnChunk, long probeFailures,
                           long failOpen) {
        public String render() {
            return "SpawnChunkGate enabled=" + gateEnabled
                    + " latchedOff=" + latchedOff
                    + " decisions=" + decisions
                    + " unloadAllowed=" + unloadAllowed
                    + " kept[gateOff=" + keptGateOff
                    + " settings=" + keptSettingsVanilla
                    + " players=" + keptPlayersOnline
                    + " grace=" + keptGrace + "]"
                    + " notSpawn=" + notSpawnChunk
                    + " probeFailures=" + probeFailures
                    + " failOpen=" + failOpen;
        }
    }

    /**
     * Platform facts for one query. Implementations may read live server
     * state and may throw; the gate turns a throw into keep-loaded.
     */
    public interface Probe {
        boolean isSpawnChunk() throws Exception;
        boolean playersOnline() throws Exception;
    }

    private final long graceTicks;
    private boolean gateEnabled;      // default off, see class doc
    private boolean latchedOff;
    private long graceUntilTick = Long.MIN_VALUE;
    private boolean playersWereOnline;
    private int consecutiveProbeFailures;

    private long decisions, unloadAllowed, keptGateOff, keptSettingsVanilla;
    private long keptPlayersOnline, keptGrace, notSpawnChunk;
    private long probeFailures, failOpen;

    public SpawnChunkGate() { this(DEFAULT_GRACE_TICKS); }

    public SpawnChunkGate(long graceTicks) {
        this.graceTicks = Math.max(0L, graceTicks);
    }

    /**
     * Explicit opt-in/opt-out. Enabling (re)arms the grace period from
     * {@code nowTick} and clears a failure latch. Disabling is immediate:
     * the next decision keeps chunks loaded.
     */
    public void setGateEnabled(boolean enabled, long nowTick) {
        gateEnabled = enabled;
        if (enabled) {
            latchedOff = false;
            consecutiveProbeFailures = 0;
            graceUntilTick = nowTick + graceTicks;
        }
    }

    public boolean isGateEnabled() { return gateEnabled && !latchedOff; }

    /** Adapter calls this on world load: restart the grace period. */
    public void onWorldLoad(long nowTick) {
        graceUntilTick = Math.max(graceUntilTick, nowTick + graceTicks);
        playersWereOnline = false;
    }

    /**
     * Decide for one chunk. {@code settings} may be null (fail open).
     * {@code allowUnloadWithPlayers} is a per-call caller assertion and
     * should stay false unless the platform knows unloading is safe with
     * players present (e.g. a dimension nobody is in). Never throws.
     */
    public Decision decide(ClientExtrasSettings settings, boolean isSpawnChunk,
                           boolean playersOnline, boolean allowUnloadWithPlayers,
                           long nowTick) {
        decisions++;
        try {
            if (!isSpawnChunk) {
                notSpawnChunk++;
                // Not our call: report keepLoaded=false so vanilla chunk
                // rules apply untouched, exactly as SpawnChunkPolicy does.
                return new Decision(false, Reason.NOT_SPAWN_CHUNK);
            }
            if (latchedOff) { failOpen++; return Decision.keep(Reason.LATCHED_OFF); }
            if (!gateEnabled) { keptGateOff++; return Decision.keep(Reason.GATE_OFF); }
            if (settings == null) {
                failOpen++;
                return Decision.keep(Reason.SETTINGS_VANILLA);
            }
            // Reuse the pure policy for the settings/players layers so the
            // two can never drift apart.
            boolean policyKeeps = SpawnChunkPolicy.shouldKeepLoaded(
                    settings, true, playersOnline, allowUnloadWithPlayers);
            if (policyKeeps) {
                if (playersOnline && !allowUnloadWithPlayers
                        && settings.extrasEnabled && !settings.keepSpawnChunksLoaded) {
                    keptPlayersOnline++;
                    notePlayers(playersOnline, nowTick);
                    return Decision.keep(Reason.PLAYERS_ONLINE);
                }
                keptSettingsVanilla++;
                return Decision.keep(Reason.SETTINGS_VANILLA);
            }
            notePlayers(playersOnline, nowTick);
            if (nowTick < graceUntilTick) {
                keptGrace++;
                return Decision.keep(Reason.GRACE_PERIOD);
            }
            unloadAllowed++;
            return new Decision(false, Reason.UNLOAD_ALLOWED);
        } catch (Throwable t) {
            failOpen++;
            return Decision.keep(Reason.PROBE_FAILURE);
        }
    }

    /**
     * Probe form: reads platform facts through {@code probe}. A throwing
     * or null probe fails open to keep-loaded and counts toward the
     * session latch. Never throws.
     */
    public Decision decide(ClientExtrasSettings settings, Probe probe,
                           boolean allowUnloadWithPlayers, long nowTick) {
        if (settings == null) { // fail open, same as the boolean form
            decisions++;
            failOpen++;
            return Decision.keep(Reason.SETTINGS_VANILLA);
        }
        final boolean spawn;
        final boolean players;
        try {
            if (probe == null) throw new IllegalStateException("null probe");
            spawn = probe.isSpawnChunk();
            players = probe.playersOnline();
        } catch (Throwable t) {
            decisions++;
            probeFailures++;
            failOpen++;
            if (++consecutiveProbeFailures >= MAX_CONSECUTIVE_PROBE_FAILURES) {
                latchedOff = true;
            }
            return Decision.keep(Reason.PROBE_FAILURE);
        }
        consecutiveProbeFailures = 0;
        return decide(settings, spawn, players, allowUnloadWithPlayers, nowTick);
    }

    public Counters counters() {
        return new Counters(gateEnabled, latchedOff, decisions, unloadAllowed,
                keptGateOff, keptSettingsVanilla, keptPlayersOnline, keptGrace,
                notSpawnChunk, probeFailures, failOpen);
    }

    /** Last-player-left edge restarts grace so a quick rejoin is seamless. */
    private void notePlayers(boolean playersOnline, long nowTick) {
        if (playersWereOnline && !playersOnline) {
            graceUntilTick = Math.max(graceUntilTick, nowTick + graceTicks);
        }
        playersWereOnline = playersOnline;
    }
}
