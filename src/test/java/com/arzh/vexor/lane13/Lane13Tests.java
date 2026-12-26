package com.arzh.vexor.lane13;

import com.arzh.vexor.client.render.extras.ClientExtrasSettings;
import com.arzh.vexor.client.render.extras.SpawnChunkGate;
import com.arzh.vexor.diag.LeakWatch;
import com.arzh.vexor.diag.LeakWatchHooks;

import java.util.concurrent.atomic.AtomicInteger;

/** Lane13 pure-Java harness: no Minecraft, exit non-zero on any failure. */
public final class Lane13Tests {
    static int checks;
    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        leakHooksDefaultOffAndLifecycle();
        leakHooksFailOpenAndLatch();
        leakHooksBounds();
        spawnGateDefaultsSafe();
        spawnGateOptInGraceAndPlayers();
        spawnGateFailOpenAndLatch();
        System.out.println("Lane13Tests: " + checks + " checks passed");
    }

    static void leakHooksDefaultOffAndLifecycle() {
        LeakWatchHooks hooks = new LeakWatchHooks(new LeakWatch(8), 1000);
        AtomicInteger value = new AtomicInteger();
        ok(!hooks.isEnabled(), "hooks default off");
        ok(!hooks.registerGauge("g", value::get), "register dropped while off");
        ok(!hooks.watchObject("w", new Object()), "watch dropped while off");
        hooks.onTick(0);
        ok(hooks.counters().sampleRounds() == 0, "no sampling while off");
        ok(hooks.onLifecycle(LeakWatchHooks.Phase.WORLD_UNLOAD, "w", null).isEmpty(),
                "no report while off");

        hooks.setEnabled(true);
        ok(hooks.registerGauge("leaky", () -> value.getAndAdd(5)), "gauge registered");
        Object world = new Object();
        ok(hooks.onLifecycle(LeakWatchHooks.Phase.WORLD_LOAD, "world", world).isEmpty(),
                "load returns no report");
        // Interval gate: ticks inside 1s do not resample.
        hooks.onTick(0);
        long rounds = hooks.counters().sampleRounds();
        hooks.onTick(500);
        ok(hooks.counters().sampleRounds() == rounds, "interval suppresses tick");
        for (int i = 1; i <= 10; i++) hooks.onTick(i * 1000L);
        var report = hooks.onLifecycle(LeakWatchHooks.Phase.WORLD_UNLOAD, "world", null);
        ok(report.isPresent(), "unload returns report");
        ok(report.get().growingGauges().stream().anyMatch(g -> g.startsWith("leaky")),
                "sustained growth flagged: " + report.get().growingGauges());
        ok(report.get().watchedAlive() >= 1, "watched world still alive (weak, held by test)");
        ok(hooks.counters().lifecycleEvents() == 2, "lifecycle counted");
        ok(hooks.counters().render().contains("LeakWatchHooks"), "counters render");
        hooks.setEnabled(false);
        long samples = hooks.counters().gaugeSamples();
        hooks.onTick(999_000);
        ok(hooks.counters().gaugeSamples() == samples, "off stops sampling");
    }

    static void leakHooksFailOpenAndLatch() {
        LeakWatchHooks hooks = new LeakWatchHooks(new LeakWatch(8), 250);
        hooks.setEnabled(true);
        hooks.registerGauge("boom", () -> { throw new RuntimeException("x"); });
        hooks.registerGauge("nan", () -> Double.NaN);
        hooks.registerGauge("fine", () -> 42);
        for (int i = 0; i < 3; i++) hooks.onTick(i * 250L); // must not throw
        ok(hooks.counters().gaugeFailures() == 6, "failures counted, fine gauge sampled");
        ok(hooks.counters().gaugeSamples() == 3, "good gauge unaffected");
        ok(hooks.counters().latchedOff() && !hooks.isEnabled(), "latch after 3 bad rounds");
        hooks.onTick(10_000);
        ok(hooks.counters().sampleRounds() == 3, "latched: no more rounds");
        hooks.setEnabled(true); // manual re-arm
        ok(hooks.isEnabled() && !hooks.counters().latchedOff(), "re-arm clears latch");
    }

    static void leakHooksBounds() {
        LeakWatchHooks hooks = new LeakWatchHooks(new LeakWatch(8), 250);
        hooks.setEnabled(true);
        for (int i = 0; i < LeakWatchHooks.MAX_GAUGES + 5; i++)
            hooks.registerGauge("g" + i, () -> 1);
        ok(hooks.counters().gaugesDropped() == 5, "gauge cap enforced");
        ok(hooks.registerGauge("g0", () -> 2), "replace existing gauge allowed at cap");
        for (int i = 0; i < LeakWatchHooks.MAX_WATCHED + 3; i++)
            hooks.watchObject("w", new Object());
        ok(hooks.counters().watchedRegistered() == LeakWatchHooks.MAX_WATCHED,
                "watched cap enforced");
        ok(hooks.counters().watchedDropped() == 3, "watched drops counted");
        ok(!hooks.registerGauge(null, () -> 1) && !hooks.watchObject("w", null),
                "nulls dropped, not thrown");
    }

    static ClientExtrasSettings optedIn() {
        ClientExtrasSettings s = new ClientExtrasSettings();
        s.extrasEnabled = true;
        s.keepSpawnChunksLoaded = false; // explicit opt-in to unloading
        return s;
    }

    static void spawnGateDefaultsSafe() {
        SpawnChunkGate gate = new SpawnChunkGate(200);
        ok(!gate.isGateEnabled(), "gate default off");
        var d = gate.decide(optedIn(), true, false, false, 10_000);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.GATE_OFF,
                "default gate keeps spawn chunks even when settings opt in");
        gate.setGateEnabled(true, 0);
        var vanilla = new ClientExtrasSettings(); // keepSpawnChunksLoaded=true default
        d = gate.decide(vanilla, true, false, false, 10_000);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.SETTINGS_VANILLA,
                "vanilla settings keep loaded");
        ClientExtrasSettings extrasOff = optedIn();
        extrasOff.extrasEnabled = false;
        d = gate.decide(extrasOff, true, false, false, 10_000);
        ok(d.keepLoaded(), "extras master off keeps loaded");
        d = gate.decide(null, true, false, false, 10_000);
        ok(d.keepLoaded() && gate.counters().failOpen() >= 1, "null settings fail open");
        d = gate.decide(optedIn(), false, false, false, 10_000);
        ok(!d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.NOT_SPAWN_CHUNK,
                "non-spawn chunk untouched by policy");
    }

    static void spawnGateOptInGraceAndPlayers() {
        SpawnChunkGate gate = new SpawnChunkGate(200);
        gate.setGateEnabled(true, 1000);
        var s = optedIn();
        var d = gate.decide(s, true, false, false, 1100);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.GRACE_PERIOD,
                "grace after enable");
        d = gate.decide(s, true, false, false, 1200);
        ok(!d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.UNLOAD_ALLOWED,
                "unload allowed after grace, no players");
        d = gate.decide(s, true, true, false, 1300);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.PLAYERS_ONLINE,
                "players guard");
        d = gate.decide(s, true, false, false, 1400); // last player left at 1400
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.GRACE_PERIOD,
                "grace restarts when last player leaves");
        d = gate.decide(s, true, false, false, 1600);
        ok(!d.keepLoaded(), "unload again after leave-grace");
        d = gate.decide(s, true, true, true, 1700); // explicit caller assertion
        ok(!d.keepLoaded(), "allowUnloadWithPlayers honoured when asserted");
        gate.onWorldLoad(2000);
        d = gate.decide(s, true, false, false, 2100);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.GRACE_PERIOD,
                "grace after world load");
        gate.setGateEnabled(false, 3000);
        d = gate.decide(s, true, false, false, 9999);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.GATE_OFF,
                "disable is immediate");
        var c = gate.counters();
        ok(c.unloadAllowed() == 3 && c.keptPlayersOnline() == 1 && c.keptGrace() == 3,
                "counters: " + c.render());
    }

    static void spawnGateFailOpenAndLatch() {
        SpawnChunkGate gate = new SpawnChunkGate(0);
        gate.setGateEnabled(true, 0);
        var s = optedIn();
        SpawnChunkGate.Probe boom = new SpawnChunkGate.Probe() {
            public boolean isSpawnChunk() { throw new RuntimeException("x"); }
            public boolean playersOnline() { return false; }
        };
        for (int i = 0; i < 3; i++) {
            var d = gate.decide(s, boom, false, i);
            ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.PROBE_FAILURE,
                    "probe throw fails open");
        }
        ok(gate.counters().latchedOff() && !gate.isGateEnabled(), "latch after 3 probe failures");
        var d = gate.decide(s, true, false, false, 100);
        ok(d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.LATCHED_OFF,
                "latched gate keeps loaded");
        d = gate.decide(s, null, false, 100);
        ok(d.keepLoaded(), "null probe fails open");
        d = gate.decide(null, boom, false, 100);
        ok(d.keepLoaded(), "null settings + probe fails open");
        gate.setGateEnabled(true, 1000); // manual re-arm, grace 0
        SpawnChunkGate.Probe good = new SpawnChunkGate.Probe() {
            public boolean isSpawnChunk() { return true; }
            public boolean playersOnline() { return false; }
        };
        d = gate.decide(s, good, false, 1000);
        ok(!d.keepLoaded() && d.reason() == SpawnChunkGate.Reason.UNLOAD_ALLOWED,
                "re-armed gate works via probe");
        ok(gate.counters().probeFailures() >= 3 && gate.counters().failOpen() >= 4,
                "fail-open counters: " + gate.counters().render());
    }
}
