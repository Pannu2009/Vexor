package com.arzh.vexor.diag;

import com.arzh.vexor.diag.FeatureRegistry.Area;
import com.arzh.vexor.diag.FeatureRegistry.GateKind;
import com.arzh.vexor.diag.FeatureRegistry.Snapshot;
import com.arzh.vexor.diag.FeatureRegistry.State;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure-Java harness: exits non-zero / prints FAIL on any broken check. */
public final class FeatureRegistryTests {
    private static int checks;

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) {
            System.out.println("FAIL " + what);
            System.exit(1);
        }
    }

    private static void expectThrow(Runnable r, String what) {
        checks++;
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        System.out.println("FAIL expected throw: " + what);
        System.exit(1);
    }

    public static void main(String[] args) {
        FeatureRegistry reg = FeatureRegistry.defaults();

        // Exactly 18 areas, unique ids, Saturn outside the count.
        List<Area> areas = reg.areas();
        check(areas.size() == 18, "18 areas, got " + areas.size());
        Set<String> ids = new HashSet<>();
        for (Area a : areas) check(ids.add(a.id()), "unique id " + a.id());
        check(reg.skippedAreas().size() == 1, "one skipped area");
        check(reg.skippedAreas().get(0).id().equals("saturn"), "skipped is saturn");
        check(reg.skippedAreas().get(0).state() == State.SKIPPED, "saturn SKIPPED");
        check(!ids.contains("saturn"), "saturn not in the 18");

        // Honest defaults: 1 dead, 17 partial, nothing live or missing.
        Snapshot snap = reg.snapshot();
        check(snap.counts().getOrDefault(State.DEAD, 0) == 1, "one DEAD");
        check(snap.counts().getOrDefault(State.PARTIAL, 0) == 17, "17 PARTIAL");
        check(snap.counts().getOrDefault(State.LIVE, 0) == 0, "none LIVE yet");
        check(snap.counts().getOrDefault(State.MISSING, 0) == 0, "none MISSING");
        Area dead = reg.byId(FeatureRegistry.DEAD_LIGHTING_ID);
        check(dead != null && dead.state() == State.DEAD, "lighting DEAD");
        check(dead.gateKind() == GateKind.NONE && dead.gateId().equals("-"),
                "dead area has no gate");

        // Every area: gate id or explicit "-", fail-open + evidence present.
        for (Area a : areas) {
            check(!a.gateId().isBlank(), "gateId present " + a.id());
            check(!a.failOpen().isBlank(), "failOpen present " + a.id());
            check(!a.evidence().isBlank(), "evidence present " + a.id());
            check(a.part() >= 1 && a.part() <= 10, "part in range " + a.id());
            if (a.gateKind() == GateKind.OPT_IN_DEFAULT_OFF) {
                check(!a.presetMayTouch(), "throttle preset-excluded " + a.id());
            }
        }
        // Known throttles are opt-in default-off.
        for (String id : List.of("entity-tick-skip", "ai-task-throttle",
                "spawn-chunk-policy", "entity-render-distance")) {
            check(reg.byId(id).gateKind() == GateKind.OPT_IN_DEFAULT_OFF,
                    id + " opt-in default-off");
        }
        check(reg.byId("nope") == null, "unknown id -> null");

        // Log lines: summary + dead + skipped, exact shapes.
        List<String> lines = reg.diagnosticsLogLines();
        check(lines.size() == 3, "3 diagnostics lines");
        check(lines.get(0).equals(
                "VEXOR features: 18 areas partial=17 dead=1 skipped=1"),
                "summary line: " + lines.get(0));
        check(lines.get(1).contains("absent/dead")
                && lines.get(1).contains("vanilla lighting"), "dead line");
        check(lines.get(2).contains("saturn skipped by instruction"),
                "skipped line");
        check(snap.render().lines().count() == 20,
                "render = summary + 18 + 1 skipped");

        // Promotion needs evidence; dead/skipped are immutable.
        expectThrow(() -> reg.setState("world-noise", State.LIVE, " "),
                "LIVE without evidence");
        expectThrow(() -> reg.setState(FeatureRegistry.DEAD_LIGHTING_ID,
                State.PARTIAL, "revive"), "dead immutable");
        expectThrow(() -> reg.setState("saturn", State.PARTIAL, "build it"),
                "skipped immutable");
        expectThrow(() -> reg.setState("world-noise", State.DEAD, "kill"),
                "no setState to DEAD");
        expectThrow(() -> reg.setState("nope", State.LIVE, "x"), "unknown id");

        reg.setState("world-noise", State.LIVE, "worldgen adapter wired + boot checked");
        Snapshot after = reg.snapshot();
        check(after.counts().getOrDefault(State.LIVE, 0) == 1, "promoted to LIVE");
        check(after.counts().getOrDefault(State.PARTIAL, 0) == 16, "partial drops");
        check(reg.byId("world-noise").evidence().contains("adapter wired"),
                "evidence recorded");
        // Earlier snapshot is a copy, unaffected by later mutation.
        check(snap.counts().getOrDefault(State.LIVE, 0) == 0, "snapshot immutable");

        // Tripped gates show in the summary and clear again.
        reg.markGateTripped("text-batching", "3 failures");
        check(reg.snapshot().logLine().contains("tripped=text-batching(3 failures)"),
                "tripped in log line");
        reg.clearGateTripped("text-batching");
        check(!reg.snapshot().logLine().contains("tripped="), "tripped cleared");
        expectThrow(() -> reg.markGateTripped("nope", "x"), "trip unknown id");

        System.out.println("FeatureRegistryTests: " + checks + " checks PASS");
        System.out.println(reg.snapshot().render());
        reg.diagnosticsLogLines().forEach(System.out::println);
    }
}
