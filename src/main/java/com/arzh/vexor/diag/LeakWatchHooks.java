package com.arzh.vexor.diag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.DoubleSupplier;

/**
 * Lifecycle wiring around {@link LeakWatch}: the seam a platform adapter
 * calls from world load/unload, disconnect, shutdown and a periodic tick.
 *
 * <p>Original VEXOR code. No Minecraft/NeoForge types: the adapter passes
 * plain labels, gauge suppliers and the objects to watch weakly.
 *
 * <p>Safety contract:
 * <ul>
 *   <li><b>Default off.</b> A fresh instance samples nothing and registers
 *       nothing until {@link #setEnabled(boolean) setEnabled(true)}.
 *       Diagnostics must never be a surprise cost or a surprise retention
 *       path in a shipped build.</li>
 *   <li><b>Fail-open.</b> No hook ever throws into the game. A gauge
 *       supplier that throws (or returns NaN/infinity) is skipped and
 *       counted; after {@value #MAX_CONSECUTIVE_FAILURES} consecutive
 *       failed sample rounds the hooks latch themselves off for the
 *       session (manual {@code setEnabled(true)} re-arms).</li>
 *   <li><b>Bounded.</b> Gauge count and watched-object registrations are
 *       capped, so the diagnostic cannot itself grow without limit.
 *       Excess registrations are dropped and counted, never queued.</li>
 *   <li><b>Weak only.</b> Watched objects go through
 *       {@link LeakWatch#watch(Object)} (weak reference); this class keeps
 *       no strong reference to them.</li>
 * </ul>
 *
 * <p>Not thread-safe by design: call from one thread (the tick/lifecycle
 * thread), matching how {@link LeakWatch} itself is used.
 */
public final class LeakWatchHooks {

    /** Consecutive failed sample rounds before the hooks latch off. */
    public static final int MAX_CONSECUTIVE_FAILURES = 3;
    /** Hard cap on registered gauges. */
    public static final int MAX_GAUGES = 64;
    /** Hard cap on watched-object registrations per session. */
    public static final int MAX_WATCHED = 256;
    /** Default sampling interval: 1s, matching LeakWatch's 64-sample
     *  window comment (~a minute of history). */
    public static final long DEFAULT_INTERVAL_MILLIS = 1_000L;
    /** Floor for the interval so a bad config cannot sample every frame. */
    public static final long MIN_INTERVAL_MILLIS = 250L;

    /** Lifecycle points the platform adapter reports. */
    public enum Phase { WORLD_LOAD, WORLD_UNLOAD, DISCONNECT, SHUTDOWN }

    /** Immutable counters snapshot; render() is for logs/overlay text. */
    public record Counters(boolean enabled, boolean latchedOff,
                           long lifecycleEvents, long sampleRounds,
                           long gaugeSamples, long gaugeFailures,
                           long watchedRegistered, long watchedDropped,
                           long gaugesDropped, long reportsIssued,
                           long hookFailures) {
        public String render() {
            return "LeakWatchHooks enabled=" + enabled
                    + " latchedOff=" + latchedOff
                    + " events=" + lifecycleEvents
                    + " rounds=" + sampleRounds
                    + " gaugeSamples=" + gaugeSamples
                    + " gaugeFailures=" + gaugeFailures
                    + " watched=" + watchedRegistered
                    + " watchedDropped=" + watchedDropped
                    + " gaugesDropped=" + gaugesDropped
                    + " reports=" + reportsIssued
                    + " hookFailures=" + hookFailures;
        }
    }

    private final LeakWatch watch;
    private final long intervalMillis;
    private final Map<String, DoubleSupplier> gauges = new LinkedHashMap<>();

    private boolean enabled;          // default off, see class doc
    private boolean latchedOff;
    private long lastSampleMillis = Long.MIN_VALUE;
    private int consecutiveFailedRounds;

    private long lifecycleEvents, sampleRounds, gaugeSamples, gaugeFailures;
    private long watchedRegistered, watchedDropped, gaugesDropped;
    private long reportsIssued, hookFailures;

    public LeakWatchHooks() {
        this(new LeakWatch(), DEFAULT_INTERVAL_MILLIS);
    }

    public LeakWatchHooks(LeakWatch watch, long intervalMillis) {
        this.watch = Objects.requireNonNull(watch, "watch");
        this.intervalMillis = Math.max(MIN_INTERVAL_MILLIS, intervalMillis);
        this.watch.setEnabled(false); // hooks own the gate; start off
    }

    /**
     * Master gate. Turning on re-arms a failure latch. Turning off stops
     * sampling immediately; already-collected history stays reportable.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (enabled) {
            latchedOff = false;
            consecutiveFailedRounds = 0;
            lastSampleMillis = Long.MIN_VALUE; // sample on next tick
        }
        watch.setEnabled(enabled);
    }

    public boolean isEnabled() { return enabled && !latchedOff; }

    /**
     * Register (or replace) a named gauge. Returns false when dropped:
     * hooks off, null/blank name, null supplier, or gauge cap reached.
     * Never throws.
     */
    public boolean registerGauge(String name, DoubleSupplier supplier) {
        try {
            if (!isEnabled() || name == null || name.isBlank() || supplier == null) {
                gaugesDropped++;
                return false;
            }
            if (!gauges.containsKey(name) && gauges.size() >= MAX_GAUGES) {
                gaugesDropped++;
                return false;
            }
            gauges.put(name, supplier);
            return true;
        } catch (Throwable t) {
            hookFailures++;
            return false;
        }
    }

    /**
     * Watch an object weakly (e.g. a world/level instance on load, so a
     * later report shows whether it was actually collected after unload).
     * The label is only for the caller's own bookkeeping; nothing strong
     * is retained. Returns false when dropped. Never throws.
     */
    public boolean watchObject(String label, Object object) {
        try {
            if (!isEnabled() || object == null) {
                watchedDropped++;
                return false;
            }
            if (watchedRegistered >= MAX_WATCHED) {
                watchedDropped++;
                return false;
            }
            watch.watch(object);
            watchedRegistered++;
            return true;
        } catch (Throwable t) {
            hookFailures++;
            return false;
        }
    }

    /**
     * Periodic tick from the adapter. Samples every gauge at most once
     * per interval. {@code nowMillis} is caller-supplied (monotonic
     * preferred) so this stays deterministic and testable. Never throws.
     */
    public void onTick(long nowMillis) {
        if (!isEnabled()) return;
        if (lastSampleMillis != Long.MIN_VALUE
                && nowMillis - lastSampleMillis < intervalMillis) return;
        lastSampleMillis = nowMillis;
        sampleRound();
    }

    /**
     * Lifecycle hook. WORLD_LOAD optionally watches {@code subject}
     * weakly; WORLD_UNLOAD / DISCONNECT / SHUTDOWN take a final sample
     * round and return a report for the adapter to log. Empty when the
     * hooks are off. Never throws — a diagnostic must not break unload.
     */
    public Optional<LeakWatch.WatchReport> onLifecycle(Phase phase, String label,
                                                       Object subject) {
        try {
            if (!isEnabled() || phase == null) return Optional.empty();
            lifecycleEvents++;
            switch (phase) {
                case WORLD_LOAD -> {
                    if (subject != null) watchObject(label, subject);
                    sampleRound();
                    return Optional.empty();
                }
                case WORLD_UNLOAD, DISCONNECT, SHUTDOWN -> {
                    sampleRound();
                    reportsIssued++;
                    return Optional.of(watch.report());
                }
            }
            return Optional.empty();
        } catch (Throwable t) {
            hookFailures++;
            return Optional.empty();
        }
    }

    /** Current report, or empty when off. Never throws. */
    public Optional<LeakWatch.WatchReport> report() {
        try {
            if (!isEnabled()) return Optional.empty();
            reportsIssued++;
            return Optional.of(watch.report());
        } catch (Throwable t) {
            hookFailures++;
            return Optional.empty();
        }
    }

    public Counters counters() {
        return new Counters(enabled, latchedOff, lifecycleEvents, sampleRounds,
                gaugeSamples, gaugeFailures, watchedRegistered, watchedDropped,
                gaugesDropped, reportsIssued, hookFailures);
    }

    /** Underlying watcher, for adapters that need samplesTaken()/gaugeCount(). */
    public LeakWatch watch() { return watch; }

    private void sampleRound() {
        sampleRounds++;
        boolean anyFailure = false;
        for (Map.Entry<String, DoubleSupplier> e : gauges.entrySet()) {
            try {
                double value = e.getValue().getAsDouble();
                if (!Double.isFinite(value)) { // NaN/Inf would poison the slope
                    gaugeFailures++;
                    anyFailure = true;
                    continue;
                }
                watch.sampleGauge(e.getKey(), value);
                gaugeSamples++;
            } catch (Throwable t) {
                gaugeFailures++;
                anyFailure = true;
            }
        }
        if (anyFailure && !gauges.isEmpty()) {
            if (++consecutiveFailedRounds >= MAX_CONSECUTIVE_FAILURES) {
                latchedOff = true;
                watch.setEnabled(false);
            }
        } else {
            consecutiveFailedRounds = 0;
        }
    }
}
