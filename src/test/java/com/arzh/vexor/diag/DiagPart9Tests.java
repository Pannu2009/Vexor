package com.arzh.vexor.diag;

public final class DiagPart9Tests {
    static int checks;
    static void ok(boolean c, String m) { checks++; if (!c) throw new AssertionError(m); }
    public static void main(String[] args) {
        LeakWatch watch = new LeakWatch(16);
        for (int i = 0; i < 16; i++) watch.sampleGauge("flat", 100);
        for (int i = 0; i < 16; i++) watch.sampleGauge("leaky", i * 5.0);
        for (int i = 0; i < 16; i++) watch.sampleGauge("noisy", 100 + (i % 2 == 0 ? 3 : -3));
        var report = watch.report();
        ok(report.growingGauges().size() == 1 && report.growingGauges().get(0).startsWith("leaky"),
            "only sustained growth flagged: " + report.growingGauges());
        Object kept = new Object();
        watch.watch(kept);
        watch.watch(new Object());
        System.gc();
        var report2 = watch.report();
        ok(report2.watchedAlive() >= 1, "kept object alive");
        ok(report2.render().contains("LeakWatch"), "report renders");
        watch.setEnabled(false);
        long before = watch.samplesTaken();
        watch.sampleGauge("flat", 999);
        ok(watch.samplesTaken() == before, "gate off no sampling");
        LeakWatch.GrowthTracker tracker = new LeakWatch.GrowthTracker(8);
        for (int i = 0; i < 7; i++) tracker.sample(i * 10.0);
        ok(!tracker.growing(), "not flagged before window full");
        tracker.sample(70);
        ok(tracker.growing() && tracker.slope() > 9.9, "slope detected");
        System.out.println("DiagPart9Tests: " + checks + " checks passed");
    }
}
