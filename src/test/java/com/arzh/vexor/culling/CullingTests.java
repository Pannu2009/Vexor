package com.arzh.vexor.culling;

import com.arzh.vexor.client.render.extras.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class CullingTests {
    static int checks, failures;
    static void ok(boolean c, String name) {
        checks++; if (!c) { failures++; System.out.println("FAIL " + name); }
    }
    static BoundsBox boxAt(double x) { return new BoundsBox(x, 64, 0, x + 1, 66, 1); }

    public static void main(String[] args) throws Exception {
        // Arbiter: occluded far entity skipped, visible drawn, exempt drawn, near drawn
        FeatureSwitch gate = new FeatureSwitch("test", true, 3, s -> { });
        EntityVisibilityArbiter arb = new EntityVisibilityArbiter(gate,
            new RenderDistancePolicy(0), (cx, cy, cz, t) -> t.minX() > 50, 256);
        ok(!arb.shouldDraw(new EntityProbe(1, boxAt(100), false), 0, 65, 0, 1), "occluded skipped");
        ok(arb.shouldDraw(new EntityProbe(2, boxAt(30), false), 0, 65, 0, 1), "visible drawn");
        ok(arb.shouldDraw(new EntityProbe(3, boxAt(100), true), 0, 65, 0, 1), "exempt drawn");
        ok(arb.shouldDraw(new EntityProbe(4, boxAt(4), false), 0, 65, 0, 1), "near drawn");
        // cache: same verdict within TTL without new probe
        AtomicInteger probes = new AtomicInteger();
        EntityVisibilityArbiter arb2 = new EntityVisibilityArbiter(
            new FeatureSwitch("t2", true, 3, s -> { }), new RenderDistancePolicy(0),
            (cx, cy, cz, t) -> { probes.incrementAndGet(); return true; }, 256);
        ok(!arb2.shouldDraw(new EntityProbe(9, boxAt(100), false), 0, 65, 0, 10), "probe occluded");
        ok(!arb2.shouldDraw(new EntityProbe(9, boxAt(100), false), 0, 65, 0, 12), "cached occluded");
        ok(probes.get() == 1, "cache avoided reprobe");
        ok(!arb2.shouldDraw(new EntityProbe(9, boxAt(100), false), 0, 65, 0, 20), "ttl expiry reprobe");
        ok(probes.get() == 2, "reprobe after ttl");
        // budget exhausted -> fail-open draw
        EntityVisibilityArbiter arb3 = new EntityVisibilityArbiter(
            new FeatureSwitch("t3", true, 3, s -> { }), new RenderDistancePolicy(0),
            (cx, cy, cz, t) -> true, 1);
        ok(!arb3.shouldDraw(new EntityProbe(1, boxAt(100), false), 0, 65, 0, 1), "budget first");
        ok(arb3.shouldDraw(new EntityProbe(2, boxAt(100), false), 0, 65, 0, 1), "budget out draws");
        // distance cap + hysteresis + size scaling
        RenderDistancePolicy pol = new RenderDistancePolicy(64);
        ok(pol.capFor(boxAt(0)) > 16 && pol.capFor(boxAt(0)) < 512, "cap in range");
        ok(new RenderDistancePolicy(0).capFor(boxAt(0)) == Double.POSITIVE_INFINITY, "cap off");
        EntityVisibilityArbiter arb4 = new EntityVisibilityArbiter(
            new FeatureSwitch("t4", true, 3, s -> { }), new RenderDistancePolicy(32),
            (cx, cy, cz, t) -> false, 256);
        ok(!arb4.shouldDraw(new EntityProbe(1, boxAt(200), false), 0, 65, 0, 1), "distance skipped");
        // fail-open on throwing sampler + gate trips after limit, logs once
        AtomicInteger logs = new AtomicInteger();
        FeatureSwitch g5 = new FeatureSwitch("t5", true, 2, s -> logs.incrementAndGet());
        EntityVisibilityArbiter arb5 = new EntityVisibilityArbiter(g5,
            new RenderDistancePolicy(0),
            (cx, cy, cz, t) -> { throw new RuntimeException("boom"); }, 256);
        ok(arb5.shouldDraw(new EntityProbe(1, boxAt(100), false), 0, 65, 0, 1), "throw draws 1");
        ok(arb5.shouldDraw(new EntityProbe(2, boxAt(100), false), 0, 65, 0, 1), "throw draws 2");
        ok(g5.tripped() && logs.get() == 1, "gate tripped log once");
        ok(arb5.shouldDraw(new EntityProbe(3, boxAt(100), false), 0, 65, 0, 2), "tripped draws");
        // gate off -> draw
        FeatureSwitch g6 = new FeatureSwitch("t6", false, 1, s -> { });
        EntityVisibilityArbiter arb6 = new EntityVisibilityArbiter(g6,
            new RenderDistancePolicy(16), (cx, cy, cz, t) -> true, 0);
        ok(arb6.shouldDraw(new EntityProbe(1, boxAt(500), false), 0, 65, 0, 1), "gate off draws");

        // Extras defaults vanilla-preserving
        ClientExtrasSettings s = new ClientExtrasSettings(); s.sanitise();
        ok(s.entityDistanceCapBlocks == 0 && s.particleCapPerFrame == 0
           && s.particleDensityPercent == 100 && s.toastConcurrencyCap == 0
           && s.weatherDensityLevel == 0 && s.keepSpawnChunksLoaded, "defaults vanilla");
        // particle density exact ratio + cap
        ClientExtrasSettings s2 = new ClientExtrasSettings(); s2.extrasEnabled = true;
        s2.particleDensityPercent = 50; s2.sanitise();
        ParticleBudgeter pb = new ParticleBudgeter(s2);
        int admitted = 0; for (int i = 0; i < 1000; i++) if (pb.admit(1)) admitted++;
        ok(admitted == 500, "density 50% exact got " + admitted);
        ClientExtrasSettings s3 = new ClientExtrasSettings(); s3.extrasEnabled = true;
        s3.particleCapPerFrame = 100; s3.sanitise();
        ParticleBudgeter pb2 = new ParticleBudgeter(s3);
        int a2 = 0; for (int i = 0; i < 500; i++) if (pb2.admit(1)) a2++;
        ok(a2 == 100, "particle cap exact");
        // toast coalesce + cap
        ClientExtrasSettings s4 = new ClientExtrasSettings(); s4.extrasEnabled = true;
        s4.toastCoalesceMillis = 2000; s4.toastConcurrencyCap = 2; s4.sanitise();
        ToastQueuePolicy tq = new ToastQueuePolicy(s4);
        ok(tq.admit("a", 0, 0) == ToastQueuePolicy.Admission.SHOW, "toast show");
        ok(tq.admit("a", 0, 1000) == ToastQueuePolicy.Admission.COALESCE, "toast coalesce");
        ok(tq.admit("b", 2, 5000) == ToastQueuePolicy.Admission.DROP_FULL, "toast full");
        ok(tq.admit("a", 0, 5000) == ToastQueuePolicy.Admission.SHOW, "toast after window");
        // weather + spawn chunk
        ClientExtrasSettings s5 = new ClientExtrasSettings(); s5.extrasEnabled = true; s5.weatherDensityLevel = 2;
        ok(WeatherDensityPolicy.scaledCount(s5, 1000) == 250, "weather quarter");
        ok(SpawnChunkPolicy.shouldKeepLoaded(new ClientExtrasSettings(), true, false, false),
           "spawn default keep");
        ClientExtrasSettings s6 = new ClientExtrasSettings(); s6.extrasEnabled = true;
        s6.keepSpawnChunksLoaded = false;
        ok(!SpawnChunkPolicy.shouldKeepLoaded(s6, true, false, false), "spawn opt-in unload");
        ok(SpawnChunkPolicy.shouldKeepLoaded(s6, true, true, false), "spawn players guard");
        ok(!SpawnChunkPolicy.shouldKeepLoaded(s6, false, false, false), "non-spawn not kept");
        // sanitise clamps
        ClientExtrasSettings s7 = new ClientExtrasSettings();
        s7.particleDensityPercent = 999; s7.weatherDensityLevel = 9; s7.sanitise();
        ok(s7.particleDensityPercent == 100 && s7.weatherDensityLevel == 2, "sanitise clamps");

        System.out.println("CullingTests: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
