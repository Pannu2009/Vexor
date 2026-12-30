package com.arzh.vexor.runtime;

import com.arzh.vexor.workload.TaskPriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java tests for the module registry/lifecycle: order, dependencies,
 * duplicate-init guard, partial-failure isolation, shutdown.
 */
@Timeout(30)
class VexorRuntimeTest {

    @AfterEach
    void tearDown() {
        VexorRuntime.shutdownShared();
    }

    @Test
    void startsModulesInRegistrationOrderWithoutDependencies() {
        List<String> order = new CopyOnWriteArrayList<>();
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", () -> order.add("A"));
        runtime.register("B", () -> order.add("B"));
        runtime.register("C", () -> order.add("C"));
        assertTrue(runtime.start());
        assertEquals(List.of("A", "B", "C"), order);
        assertTrue(runtime.isRunning());
        assertTrue(runtime.isActive("B"));
        assertEquals(3, runtime.modules().size());
        assertTrue(runtime.failures().isEmpty());
        runtime.shutdown();
    }

    @Test
    void dependenciesInitialiseBeforeDependents() {
        List<String> order = new CopyOnWriteArrayList<>();
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("Dependent", Set.of("Base"), () -> order.add("Dependent"), null);
        runtime.register("Base", () -> order.add("Base"));
        assertTrue(runtime.start());
        assertEquals(List.of("Base", "Dependent"), order);
        runtime.shutdown();
    }

    @Test
    void duplicateInitGuardSecondStartIsNoOp() {
        AtomicInteger inits = new AtomicInteger();
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", inits::incrementAndGet);
        assertTrue(runtime.start());
        assertFalse(runtime.start(), "second start must be refused");
        assertEquals(1, inits.get(), "module init must run exactly once");
        runtime.shutdown();
        assertFalse(runtime.start(), "no restart after shutdown");
        assertEquals(1, inits.get());
    }

    @Test
    void duplicateModuleIdRejected() {
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", () -> { });
        assertThrows(IllegalArgumentException.class,
                () -> runtime.register("A", () -> { }));
        assertThrows(IllegalArgumentException.class,
                () -> runtime.register(" ", () -> { }));
        runtime.shutdown();
    }

    @Test
    void registerAfterStartRejected() {
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", () -> { });
        runtime.start();
        assertThrows(IllegalStateException.class,
                () -> runtime.register("B", () -> { }));
        runtime.shutdown();
    }

    @Test
    void failingModuleIsIsolatedAndDependentsSkipped() {
        List<String> order = new CopyOnWriteArrayList<>();
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("Good1", () -> order.add("Good1"));
        runtime.register("Bad", () -> { throw new IllegalStateException("boom"); });
        runtime.register("NeedsBad", Set.of("Bad"), () -> order.add("NeedsBad"), null);
        runtime.register("Good2", () -> order.add("Good2"));
        assertTrue(runtime.start(), "start itself must not throw for a module failure");
        assertEquals(List.of("Good1", "Good2"), order);
        assertEquals(ModuleState.ACTIVE, runtime.module("Good1").state());
        assertEquals(ModuleState.FAILED, runtime.module("Bad").state());
        assertEquals("boom", runtime.module("Bad").failure().getMessage());
        assertEquals(ModuleState.SKIPPED, runtime.module("NeedsBad").state());
        assertEquals(2, runtime.failures().size());
        assertTrue(runtime.isRunning());
        runtime.shutdown();
    }

    @Test
    void missingDependencyAndCycleAreSkippedNotFatal() {
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("Orphan", Set.of("Nope"), () -> { }, null);
        runtime.register("CycleA", Set.of("CycleB"), () -> { }, null);
        runtime.register("CycleB", Set.of("CycleA"), () -> { }, null);
        runtime.register("Fine", () -> { });
        assertTrue(runtime.start());
        assertEquals(ModuleState.SKIPPED, runtime.module("Orphan").state());
        assertEquals(ModuleState.SKIPPED, runtime.module("CycleA").state());
        assertEquals(ModuleState.SKIPPED, runtime.module("CycleB").state());
        assertEquals(ModuleState.ACTIVE, runtime.module("Fine").state());
        runtime.shutdown();
    }

    @Test
    void shutdownRunsReverseOrderOnlyForActiveAndIsIdempotent() {
        List<String> stopped = new CopyOnWriteArrayList<>();
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", () -> { }, () -> stopped.add("A"));
        runtime.register("Bad", () -> { throw new RuntimeException("x"); },
                () -> stopped.add("Bad"));
        runtime.register("C", () -> { }, () -> { throw new RuntimeException("stop boom"); });
        runtime.register("D", () -> { }, () -> stopped.add("D"));
        runtime.start();
        runtime.shutdown();
        runtime.shutdown(); // idempotent, no second round
        assertEquals(List.of("D", "A"), stopped,
                "reverse order, failed module never stops, throwing stop is isolated");
        assertEquals(VexorRuntime.RuntimeState.STOPPED, runtime.state());
        assertEquals(ModuleState.STOPPED, runtime.module("A").state());
    }

    @Test
    void shutdownBeforeStartIsSafe() {
        VexorRuntime runtime = new VexorRuntime();
        runtime.register("A", () -> { });
        assertDoesNotThrow(runtime::shutdown);
        assertDoesNotThrow(runtime::shutdown);
        assertEquals(VexorRuntime.RuntimeState.STOPPED, runtime.state());
    }

    @Test
    void moduleContextExposesSharedScheduler() throws Exception {
        VexorRuntime runtime = new VexorRuntime();
        runtime.register(new VexorModule() {
            @Override public String id() { return "Worker"; }
            @Override public void init(ModuleContext context) throws Exception {
                assertSame(runtime, context.runtime());
                var handle = context.scheduler().submit(
                        "bg", TaskPriority.LOW, () -> { });
                assertTrue(handle.await(5, TimeUnit.SECONDS));
            }
        });
        assertTrue(runtime.start());
        assertTrue(runtime.isActive("Worker"));
        assertEquals(1, runtime.scheduler().metrics().completed());
        runtime.shutdown();
        assertTrue(runtime.scheduler().isShutdown());
    }

    @Test
    void sharedRuntimeIsSingleInstance() {
        VexorRuntime first = VexorRuntime.shared();
        VexorRuntime second = VexorRuntime.shared();
        assertSame(first, second);
        VexorRuntime.shutdownShared();
        assertNotSame(first, VexorRuntime.shared());
    }
}
