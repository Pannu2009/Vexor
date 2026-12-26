package com.arzh.vexor.logic.wiring;

import com.arzh.vexor.logic.CollisionBroadphase;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure-Java harness for lane 3 wiring (main-method style, matching
 * src/test LogicTests). Run instructions in lanes/lane3/REPORT.md.
 * No Minecraft types: NeoForgeLogicEvents is compile-unverified and
 * deliberately not exercised here.
 */
public final class LogicWiringTests {

    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        defaultsAreVanillaPreserving();
        configSanitiseClamps();
        gridServingRefusedByDefault();
        gridServingNeedsFreshPositions();
        collisionServiceEqualsBruteForce();
        blockEntityGateDefaultOffAndOptIn();
        aiThrottleDefaultOffAndOptIn();
        deferredQueueInlineFallbackAndDrain();
        scratchPoolLeaseReuseAndDoubleClose();
        latchTripsOnceAndFailsOpen();
        diagnosticsRender();
        System.out.println("LogicWiringTests PASS (" + checks + " checks)");
    }

    private static LogicServices services(LogicWiringConfig config) {
        return new LogicServices(config, message -> { });
    }

    private static void defaultsAreVanillaPreserving() {
        LogicWiringConfig config = LogicWiringConfig.defaults();
        check(!config.serveEntityGridQueries, "grid serving default off");
        check(!config.entityMoveTracking, "move tracking default off");
        check(!config.blockEntityTickGate, "BE tick gate default off");
        check(!config.aiTaskThrottle, "AI throttle default off");
        check(config.shadowEntityGrid, "shadow grid default on (no gameplay)");
        check(config.collisionService, "collision service default on");
        check(config.deferredQueue, "deferred queue default on");
        check(config.scratchPool, "scratch pool default on");
    }

    private static void configSanitiseClamps() {
        LogicWiringConfig config = new LogicWiringConfig();
        config.deferredQueueCapacity = 1000;
        config.blockEntityTickMaxDistance = Double.NaN;
        config.blockEntityMaxSkipIntervalTicks = 0;
        config.aiTaskBudgetPerTick = -5;
        config.sanitise();
        check(config.deferredQueueCapacity == 1024,
                "queue capacity rounded to power of two");
        check(config.blockEntityTickMaxDistance == 64.0,
                "NaN distance reset to default");
        check(config.blockEntityMaxSkipIntervalTicks == 1,
                "skip interval clamped to >= 1");
        check(config.aiTaskBudgetPerTick == 1, "AI budget clamped to >= 1");
    }

    private static void gridServingRefusedByDefault() {
        LogicServices services = services(LogicWiringConfig.defaults());
        services.onEntityJoin("minecraft:overworld", 1L, 0, 64, 0);
        services.resyncDimension("minecraft:overworld",
                List.of(new LogicServices.EntitySnapshot(1L, 0, 64, 0)), 10L);
        Optional<List<Long>> result = services.queryBox(
                "minecraft:overworld", -8, 56, -8, 8, 72, 8, 10L);
        check(result.isEmpty(),
                "serving off by default: caller must brute-force");
        check(services.diagnostics().gridQueriesRefused() == 1,
                "refusal counted");
        check(services.diagnostics().gridEntities() == 1,
                "shadow index still maintained");
    }

    private static void gridServingNeedsFreshPositions() {
        LogicWiringConfig config = LogicWiringConfig.defaults();
        config.serveEntityGridQueries = true; // explicit opt-in
        LogicServices services = services(config);
        String dim = "minecraft:overworld";
        services.resyncDimension(dim, List.of(
                new LogicServices.EntitySnapshot(1L, 0, 64, 0),
                new LogicServices.EntitySnapshot(2L, 100, 64, 100)), 10L);
        Optional<List<Long>> fresh = services.queryBox(
                dim, -8, 56, -8, 8, 72, 8, 10L);
        check(fresh.isPresent() && fresh.get().equals(List.of(1L)),
                "served on resync tick with exact set");
        Optional<List<Long>> stale = services.queryBox(
                dim, -8, 56, -8, 8, 72, 8, 11L);
        check(stale.isEmpty(),
                "refused one tick after resync (positions may be stale)");

        // With move tracking on, serving stays trusted between resyncs.
        LogicWiringConfig tracking = LogicWiringConfig.defaults();
        tracking.serveEntityGridQueries = true;
        tracking.entityMoveTracking = true;
        LogicServices tracked = services(tracking);
        tracked.resyncDimension(dim, List.of(
                new LogicServices.EntitySnapshot(1L, 0, 64, 0)), 10L);
        tracked.onEntityMoved(dim, 1L, 50, 64, 50);
        Optional<List<Long>> moved = tracked.queryBox(
                dim, 40, 56, 40, 60, 72, 60, 25L);
        check(moved.isPresent() && moved.get().equals(List.of(1L)),
                "move-tracked serving answers from current position");
    }

    private static void collisionServiceEqualsBruteForce() {
        LogicWiringConfig config = LogicWiringConfig.defaults();
        config.collisionVerifyEvery = 1; // verify every call in test
        LogicServices services = services(config);
        Random random = new Random(42L);
        for (int round = 0; round < 50; round++) {
            List<CollisionBroadphase.Aabb> boxes = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                double x = random.nextDouble() * 64 - 32;
                double y = random.nextDouble() * 64 - 32;
                double z = random.nextDouble() * 64 - 32;
                boxes.add(new CollisionBroadphase.Aabb(x, y, z,
                        x + random.nextDouble() * 4,
                        y + random.nextDouble() * 4,
                        z + random.nextDouble() * 4));
            }
            List<CollisionBroadphase.Pair> result =
                    services.collisionPairs(boxes);
            check(new HashSet<>(result).size() == result.size(),
                    "no duplicate pairs");
        }
        check(services.diagnostics().collisionVerifyChecks() == 50,
                "every call verify-checked");
        check(services.diagnostics().collisionVerifyMismatches() == 0,
                "broadphase equals brute force on random boxes");

        // Master off still returns the identical set (brute force).
        LogicWiringConfig off = LogicWiringConfig.defaults();
        off.masterEnabled = false;
        LogicServices disabled = services(off);
        List<CollisionBroadphase.Aabb> two = List.of(
                new CollisionBroadphase.Aabb(0, 0, 0, 1, 1, 1),
                new CollisionBroadphase.Aabb(1, 0, 0, 2, 1, 1),
                new CollisionBroadphase.Aabb(5, 5, 5, 6, 6, 6));
        check(disabled.collisionPairs(two)
                        .equals(List.of(new CollisionBroadphase.Pair(0, 1))),
                "touching faces overlap, master-off brute force identical");
    }

    private static void blockEntityGateDefaultOffAndOptIn() {
        LogicServices off = services(LogicWiringConfig.defaults());
        for (long tick = 0; tick < 100; tick++) {
            check(off.shouldTickBlockEntity("d", 7L, 3L,
                    Double.MAX_VALUE, tick),
                    "default off: far BE ticks every tick (vanilla)");
        }

        LogicWiringConfig config = LogicWiringConfig.defaults();
        config.blockEntityTickGate = true; // explicit opt-in
        config.blockEntityTickMaxDistance = 64.0;
        config.blockEntityMaxSkipIntervalTicks = 20;
        LogicServices on = services(config);
        double farSquared = 128.0 * 128.0;
        check(on.shouldTickBlockEntity("d", 7L, 3L, farSquared, 0L),
                "unknown BE ticks first (fail-open)");
        check(!on.shouldTickBlockEntity("d", 7L, 3L, farSquared, 1L),
                "far BE may skip after ticking");
        check(on.shouldTickBlockEntity("d", 7L, 3L, farSquared, 20L),
                "far BE ticks again at max skip interval");
        check(on.shouldTickBlockEntity("d", 7L, 3L, 100.0, 21L),
                "near BE always ticks");
        on.onChunkUnload("d", 3L);
        check(on.diagnostics().blockEntityTracked() == 0,
                "chunk unload prunes tracked BE");
        check(on.diagnostics().blockEntityTickSkipped() >= 1,
                "skips counted");
    }

    private static void aiThrottleDefaultOffAndOptIn() {
        LogicServices off = services(LogicWiringConfig.defaults());
        off.registerAiTask(1L, 20, false);
        for (long tick = 0; tick < 40; tick++) {
            check(off.aiTaskDue(1L, tick),
                    "default off: task due every tick (vanilla)");
        }

        LogicWiringConfig config = LogicWiringConfig.defaults();
        config.aiTaskThrottle = true; // explicit opt-in
        LogicServices on = services(config);
        on.registerAiTask(1L, 20, false);
        on.registerAiTask(2L, 20, true); // exempt
        int dueCount = 0;
        for (long tick = 0; tick < 40; tick++) {
            if (on.aiTaskDue(1L, tick)) {
                dueCount++;
            }
            check(on.aiTaskDue(2L, tick), "exempt task always due");
            check(on.aiTaskDue(999L, tick),
                    "unknown task due (fail-open)");
        }
        check(dueCount == 2, "period-20 task due twice in 40 ticks");
    }

    private static void deferredQueueInlineFallbackAndDrain() {
        LogicWiringConfig config = LogicWiringConfig.defaults();
        config.deferredQueueCapacity = 16;
        config.deferredDrainPerTick = 4;
        LogicServices services = services(config);
        AtomicInteger ran = new AtomicInteger();
        for (int i = 0; i < 20; i++) {
            services.deferNonGameplay(ran::incrementAndGet);
        }
        check(ran.get() == 4, "overflow beyond capacity ran inline");
        check(services.diagnostics().deferredQueued() == 16,
                "queue holds capacity");
        check(services.drainDeferred() == 4, "drain budget honoured");
        check(ran.get() == 8, "drained tasks ran");

        // A failing task is counted and does not stop the drain.
        services.deferNonGameplay(() -> {
            throw new RuntimeException("boom");
        });
        services.deferNonGameplay(ran::incrementAndGet);
        config.deferredDrainPerTick = 64; // drain the whole queue
        services.onServerTick(1L);
        check(services.diagnostics().deferredTaskErrors() == 1,
                "task error counted, not propagated");
        check(ran.get() == 21, "drain continued past failing task");

        services.deferNonGameplay(ran::incrementAndGet);
        services.shutdown();
        check(services.diagnostics().deferredDroppedOnShutdown() > 0,
                "shutdown drops queued non-gameplay work, counted");
        check(services.diagnostics().deferredQueued() == 0,
                "queue empty after shutdown");
    }

    private static void scratchPoolLeaseReuseAndDoubleClose() {
        LogicServices services = services(LogicWiringConfig.defaults());
        ArrayList<Long> first;
        try (LogicServices.ScratchLease lease = services.borrowScratchList()) {
            first = lease.list();
            lease.list().add(123L);
        }
        try (LogicServices.ScratchLease lease = services.borrowScratchList()) {
            check(lease.list() == first, "pooled list reused");
            check(lease.list().isEmpty(), "reset hook cleared the list");
        }
        LogicServices.ScratchLease lease = services.borrowScratchList();
        lease.close();
        lease.close(); // must not throw or double-release into the pool
        check(services.diagnostics().scratchReleaseErrors() == 0,
                "double close is a no-op");
        check(services.diagnostics().scratchReused() >= 1,
                "reuse counted by core");
    }

    private static void latchTripsOnceAndFailsOpen() {
        List<String> logs = new ArrayList<>();
        FeatureLatch latch = new FeatureLatch("test-feature", logs::add);
        check(latch.active(), "latch starts active");
        latch.recordFailure(new RuntimeException("boom"));
        latch.recordFailure(new RuntimeException("boom again"));
        check(latch.tripped(), "latch tripped");
        check(!latch.active(), "tripped latch suppresses optimised path");
        check(logs.size() == 1, "trip logged exactly once");
        check(latch.failures() == 2, "failures still counted");
        latch.reset();
        check(latch.active(), "reset re-arms for next session");
    }

    private static void diagnosticsRender() {
        LogicServices services = services(LogicWiringConfig.defaults());
        services.onServerTick(1L);
        String rendered = services.diagnostics().render();
        check(rendered.contains("VEXOR logic diag"), "diag header");
        check(rendered.contains("beTick enabled=false"),
                "diag shows BE gate off by default");
        check(rendered.contains("aiThrottle enabled=false"),
                "diag shows AI throttle off by default");
    }
}
