package com.arzh.vexor.client.render.extras;

import com.arzh.vexor.client.render.host.settings.UnifiedSettings;
import com.arzh.vexor.culling.BoundsBox;
import com.arzh.vexor.culling.EntityProbe;
import com.arzh.vexor.culling.MultiPointSightSampler;

import java.util.concurrent.atomic.AtomicInteger;

/** Lane 14 pure tests: coordinator, exemption, sampler, bridge. */
public final class ExtrasWiringTests {
    static int checks, failures;

    static void ok(boolean c, String name) {
        checks++;
        if (!c) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }

    static BoundsBox boxAt(double x) {
        return new BoundsBox(x, 64, 0, x + 1, 66, 1);
    }

    public static void main(String[] args) {
        // Defaults: occlusion on, everything else vanilla. Visible draws,
        // occluded far entity skips, exempt/near draw.
        ClientExtrasSettings s = new ClientExtrasSettings(); s.extrasEnabled = true;
        ExtrasCoordinator c = new ExtrasCoordinator(s,
                (cx, cy, cz, t) -> t.minX() > 50, msg -> { });
        ok(c.shouldDrawEntity(new EntityProbe(1, boxAt(30), false), 0, 65, 0, 1),
                "visible drawn");
        ok(!c.shouldDrawEntity(new EntityProbe(2, boxAt(100), false), 0, 65, 0, 1),
                "occluded skipped");
        ok(c.shouldDrawEntity(new EntityProbe(3, boxAt(100), true), 0, 65, 0, 1),
                "exempt drawn");
        ok(c.shouldDrawEntity(new EntityProbe(4, boxAt(4), false), 0, 65, 0, 1),
                "near drawn");
        ExtrasCounters.Snapshot snap = c.counters().snapshot();
        ok(snap.entitySkippedOccluded() == 1 && snap.entityExempt() == 1,
                "counters classify occluded/exempt");

        // Master gate off: everything draws, counted as gate-off.
        s.extrasEnabled = false;
        c.refresh();
        ok(c.shouldDrawEntity(new EntityProbe(2, boxAt(100), false), 0, 65, 0, 2),
                "gate off draws");
        ok(c.counters().snapshot().entityDrawnGateOff() == 1, "gate-off counted");
        s.extrasEnabled = true;
        c.refresh();

        // Occlusion off + cap off: no advice at all.
        s.entityOcclusionCulling = false;
        c.refresh();
        ok(c.shouldDrawEntity(new EntityProbe(2, boxAt(100), false), 0, 65, 0, 3),
                "occlusion off, no cap draws");

        // Distance-only mode: sampler must not hide, cap still skips far.
        s.entityDistanceCapBlocks = 32;
        c.refresh();
        ok(c.shouldDrawEntity(new EntityProbe(5, boxAt(20), false), 0, 65, 0, 4),
                "distance-only near-ish drawn despite blocked sampler");
        ok(!c.shouldDrawEntity(new EntityProbe(6, boxAt(200), false), 0, 65, 0, 4),
                "distance cap skips far");
        ok(c.counters().snapshot().entitySkippedDistance() == 1, "distance counted");

        // Cap change rebuilds: raising cap un-skips.
        s.entityDistanceCapBlocks = 512;
        s.entityOcclusionCulling = true;
        c.refresh();
        ok(!c.shouldDrawEntity(new EntityProbe(6, boxAt(200), false), 0, 65, 0, 5),
                "cap raised: occlusion decides again");

        // Throwing sampler fails open and trips only the entity gate.
        ClientExtrasSettings s2 = new ClientExtrasSettings(); s2.extrasEnabled = true;
        ExtrasCoordinator c2 = new ExtrasCoordinator(s2,
                (cx, cy, cz, t) -> { throw new RuntimeException("boom"); }, msg -> { });
        for (int i = 0; i < ExtrasCoordinator.FAILURE_LIMIT; i++) {
            ok(c2.shouldDrawEntity(new EntityProbe(10 + i, boxAt(100), false), 0, 65, 0, i),
                    "throwing sampler draws " + i);
        }
        ok(c2.anyGateTripped(), "entity gate tripped after limit");
        ok(c2.counters().snapshot().entityFailOpen() >= ExtrasCoordinator.FAILURE_LIMIT,
                "fail-open counted");
        ok(c2.admitParticle(1), "particle area unaffected by entity trip");

        // No sampler wired: occlusion never hides.
        ExtrasCoordinator c3 = new ExtrasCoordinator(new ClientExtrasSettings(), null, msg -> { });
        ok(c3.shouldDrawEntity(new EntityProbe(1, boxAt(100), false), 0, 65, 0, 1),
                "null sampler draws");

        // Particle density + cap through coordinator; defaults admit all.
        ClientExtrasSettings s4 = new ClientExtrasSettings(); s4.extrasEnabled = true;
        ExtrasCoordinator c4 = new ExtrasCoordinator(s4, null, msg -> { });
        int admitted = 0;
        for (int i = 0; i < 200; i++) {
            if (c4.admitParticle(1)) admitted++;
        }
        ok(admitted == 200, "particle defaults admit all");
        s4.particleDensityPercent = 50;
        c4.refresh();
        admitted = 0;
        for (int i = 0; i < 1000; i++) {
            if (c4.admitParticle(2)) admitted++;
        }
        ok(admitted == 500, "particle density 50 exact, got " + admitted);
        ok(c4.counters().snapshot().particleRejected() == 500, "particle rejects counted");

        // Toast: defaults show; coalesce + cap; unknown key always shows.
        ClientExtrasSettings s5 = new ClientExtrasSettings(); s5.extrasEnabled = true;
        s5.toastCoalesceMillis = 2000;
        s5.toastConcurrencyCap = 1;
        ExtrasCoordinator c5 = new ExtrasCoordinator(s5, null, msg -> { });
        ok(c5.admitToast("a", 0, 0) == ToastQueuePolicy.Admission.SHOW, "toast show");
        ok(c5.admitToast("a", 0, 1000) == ToastQueuePolicy.Admission.COALESCE,
                "toast coalesce");
        ok(c5.admitToast("b", 1, 5000) == ToastQueuePolicy.Admission.DROP_FULL,
                "toast full");
        ok(c5.admitToast(null, 99, 5000) == ToastQueuePolicy.Admission.SHOW,
                "toast unknown key shows");
        ok(c5.counters().snapshot().toastCoalesced() == 1, "toast counters");

        // Weather: full by default, quarter when opted in, gate off = full.
        ClientExtrasSettings s6 = new ClientExtrasSettings(); s6.extrasEnabled = true;
        ExtrasCoordinator c6 = new ExtrasCoordinator(s6, null, msg -> { });
        ok(c6.weatherCount(1000) == 1000, "weather default full");
        s6.weatherDensityLevel = 2;
        c6.refresh();
        ok(c6.weatherCount(1000) == 250, "weather quarter");
        ok(c6.counters().snapshot().weatherUnitsSaved() == 750, "weather saved counted");
        s6.extrasEnabled = false;
        c6.refresh();
        ok(c6.weatherCount(1000) == 1000, "weather gate off full");
        ok(c6.weatherCount(-5) == 0, "weather negative clamps to 0");

        // Exemption flags.
        ok(!EntityExemption.isExempt(EntityExemption.Flags.NONE), "no flags not exempt");
        ok(EntityExemption.isExempt(new EntityExemption.Flags(true, false, false, false, false, false)),
                "local player exempt");
        ok(EntityExemption.isExempt(new EntityExemption.Flags(false, true, false, false, false, false)),
                "glowing exempt");
        ok(EntityExemption.isExempt(null), "null flags fail open");

        // Multi-point sampler: one clear corner = visible, 1 ray spent;
        // all blocked = blocked, 9 rays spent.
        AtomicInteger rays = new AtomicInteger();
        MultiPointSightSampler partial = new MultiPointSightSampler(
                (cx, cy, cz, x, y, z) -> { rays.incrementAndGet(); return x > 100.5; });
        ok(!partial.blocked(0, 65, 0, boxAt(100)), "partly visible not blocked");
        ok(rays.get() == 1, "clear corner short-circuits, rays=" + rays.get());
        MultiPointSightSampler full = new MultiPointSightSampler(
                (cx, cy, cz, x, y, z) -> true);
        ok(full.blocked(0, 65, 0, boxAt(100)), "fully covered blocked");
        ok(full.totalRays() == 9, "full cover costs 9 rays, got " + full.totalRays());

        // Bridge: maps occlusion + density, never enables throttles.
        UnifiedSettings u = new UnifiedSettings();
        u.occlusionCulling = false;
        u.particles = UnifiedSettings.Particles.MINIMAL;
        ClientExtrasSettings s7 = new ClientExtrasSettings();
        ExtrasSettingsBridge.apply(u, s7);
        ok(!s7.entityOcclusionCulling && s7.particleDensityPercent == 15, "bridge maps fields");
        ok(s7.entityDistanceCapBlocks == 0 && s7.particleCapPerFrame == 0
                && s7.toastConcurrencyCap == 0 && s7.toastCoalesceMillis == 0
                && s7.weatherDensityLevel == 0 && s7.keepSpawnChunksLoaded,
                "bridge never enables throttles");
        u.particles = UnifiedSettings.Particles.ALL;
        ExtrasSettingsBridge.apply(u, s7);
        ok(s7.particleDensityPercent == 100, "bridge ALL density");

        System.out.println("ExtrasWiringTests: " + checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }
}
