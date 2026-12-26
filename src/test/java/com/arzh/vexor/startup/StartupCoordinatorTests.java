package com.arzh.vexor.startup;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class StartupCoordinatorTests {
    static int checks = 0;
    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        // Budget: high priority first, remainder deferred to next phase.
        StartupCoordinator c = new StartupCoordinator();
        List<String> order = new ArrayList<>();
        ok(c.register("low", 1, 5, () -> order.add("low")), "register low");
        ok(c.register("high", 10, 5, () -> order.add("high")), "register high");
        ok(c.register("mid", 5, 5, () -> order.add("mid")), "register mid");
        c.onPhase(StartupCoordinator.Phase.CLIENT_SETUP, 10);
        ok(order.equals(List.of("high", "mid")), "budget order " + order);
        ok(c.hasPending(), "low still pending");
        c.onPhase(StartupCoordinator.Phase.TICK, 10);
        ok(order.equals(List.of("high", "mid", "low")), "deferred runs later " + order);
        ok(!c.hasPending(), "settled");
        ok(c.isDone("low") && c.diagnostics().done() == 3, "done counts");

        // Dependent deferred with its dependency, not skipped for a
        // missing dependency: dep costs whole budget, child waits.
        StartupCoordinator c2 = new StartupCoordinator();
        List<String> order2 = new ArrayList<>();
        c2.register("child", 10, 5, () -> order2.add("child"), "parent");
        c2.register("parent", 1, 10, () -> order2.add("parent"));
        c2.onPhase(StartupCoordinator.Phase.CLIENT_SETUP, 10);
        ok(order2.equals(List.of("parent")), "parent first despite priority " + order2);
        ok(c2.stateOf("child") == DeferredInit.TaskState.PENDING,
                "child waiting, not skipped");
        c2.onPhase(StartupCoordinator.Phase.TICK, 10);
        ok(order2.equals(List.of("parent", "child")), "child after dep " + order2);

        // Failed dependency prunes waiting dependents, unrelated runs.
        StartupCoordinator c3 = new StartupCoordinator();
        AtomicInteger ran = new AtomicInteger();
        c3.register("bad", 10, 1, () -> { throw new RuntimeException("boom"); });
        c3.register("orphan", 1, 1, ran::incrementAndGet, "bad");
        c3.register("free", 1, 1, ran::incrementAndGet);
        c3.onPhase(StartupCoordinator.Phase.CLIENT_SETUP, 100);
        ok(ran.get() == 1, "only free ran");
        ok(c3.stateOf("orphan") == DeferredInit.TaskState.SKIPPED, "orphan skipped");
        ok(c3.diagnostics().failed() == 1 && c3.diagnostics().skipped() >= 1,
                "failure diagnostics " + c3.diagnostics());

        // Gate off: nothing runs, work retained, resumes when on.
        StartupCoordinator c4 = new StartupCoordinator();
        AtomicInteger ran4 = new AtomicInteger();
        c4.register("gated", 1, 1, ran4::incrementAndGet);
        c4.setEnabled(false);
        ok(c4.onPhase(StartupCoordinator.Phase.TICK, 100) == 0, "gate off runs 0");
        ok(ran4.get() == 0 && c4.hasPending(), "gate off retains work");
        c4.setEnabled(true);
        c4.onPhase(StartupCoordinator.Phase.TICK, 100);
        ok(ran4.get() == 1 && c4.isDone("gated"), "gate on resumes");

        // Bad registrations rejected, never throw.
        StartupCoordinator c5 = new StartupCoordinator();
        ok(!c5.register(null, 1, 1, () -> { }), "null id rejected");
        ok(!c5.register("x", 1, 1, null), "null body rejected");
        ok(c5.register("x", 1, 1, () -> { }), "x registered");
        ok(!c5.register("x", 1, 1, () -> { }), "duplicate rejected");
        ok(!c5.register("self", 1, 1, () -> { }, "self"), "self-dep rejected");
        ok(c5.diagnostics().rejected() == 4, "rejected counted");
        ok(c5.stateOf("never") == null && !c5.isDone("never"), "unknown id");

        // Cycle + missing dependency wait forever, reported pending,
        // phase still returns and unrelated work proceeds.
        StartupCoordinator c6 = new StartupCoordinator();
        AtomicInteger ran6 = new AtomicInteger();
        c6.register("a", 5, 1, ran6::incrementAndGet, "b");
        c6.register("b", 5, 1, ran6::incrementAndGet, "a");
        c6.register("ghost-child", 5, 1, ran6::incrementAndGet, "ghost");
        c6.register("solo", 1, 1, ran6::incrementAndGet);
        c6.onPhase(StartupCoordinator.Phase.CLIENT_SETUP, 100);
        ok(ran6.get() == 1, "only solo ran in cycle case");
        ok(c6.hasPending(), "cycle/missing still pending");
        ok(c6.diagnostics().waiting() == 3, "waiting reported");

        // Re-entrant phase from a task body is refused, counted.
        StartupCoordinator c7 = new StartupCoordinator();
        c7.register("reenter", 1, 1,
                () -> c7.onPhase(StartupCoordinator.Phase.TICK, 100));
        c7.onPhase(StartupCoordinator.Phase.CLIENT_SETUP, 100);
        ok(c7.isDone("reenter"), "reentering task still done");
        ok(c7.diagnostics().reentrantRefused() == 1, "reentry counted");

        // Zero budget clamps to progress, does not throw.
        StartupCoordinator c8 = new StartupCoordinator();
        AtomicInteger ran8 = new AtomicInteger();
        c8.register("one", 1, 1, ran8::incrementAndGet);
        c8.onPhase(StartupCoordinator.Phase.TICK, 0);
        ok(ran8.get() == 1, "zero budget still progresses");

        System.out.println("StartupCoordinatorTests: " + checks + " checks passed");
    }
}
