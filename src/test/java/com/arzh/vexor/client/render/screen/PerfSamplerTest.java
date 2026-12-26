package com.arzh.vexor.client.render.screen;

/** Plain-Java test (main method, no framework) for {@link PerfSampler}. */
public final class PerfSamplerTest {

    public static void main(String[] args) {
        // Window of 4: three 10ms frames (100 FPS) and one 50ms hitch (20 FPS).
        PerfSampler sampler = new PerfSampler(4, () -> 0L, () -> 0.25,
                () -> new long[]{512L * 1048576L, 2048L * 1048576L});
        sampler.recordFrameDuration(10_000_000L);
        sampler.recordFrameDuration(10_000_000L);
        sampler.recordFrameDuration(10_000_000L);
        sampler.recordFrameDuration(50_000_000L);

        PerfSampler.Reading r = sampler.reading();
        assertClose("current fps", 20.0, r.currentFps());
        // Mean frame time = 20ms -> 50 FPS average.
        assertClose("average fps", 50.0, r.averageFps());
        assertClose("min fps", 20.0, r.minFps());
        assertClose("cpu percent", 25.0, r.cpuPercent());
        if (r.ramUsedBytes() != 512L * 1048576L || r.ramMaxBytes() != 2048L * 1048576L) {
            throw new AssertionError("ram figures wrong: " + r);
        }

        // Window slides: four fresh 10ms frames push the hitch out.
        for (int i = 0; i < 4; i++) {
            sampler.recordFrameDuration(10_000_000L);
        }
        r = sampler.reading();
        assertClose("current fps after slide", 100.0, r.currentFps());
        assertClose("average fps after slide", 100.0, r.averageFps());
        assertClose("min fps after slide", 100.0, r.minFps());

        // Unknown CPU stays unknown; empty sampler reads zero FPS.
        PerfSampler empty = new PerfSampler(8, () -> 0L, () -> -1.0,
                () -> new long[]{0L, 1L});
        PerfSampler.Reading e = empty.reading();
        assertClose("empty current", 0.0, e.currentFps());
        assertClose("unknown cpu", -1.0, e.cpuPercent());

        System.out.println("PerfSamplerTest PASS");
    }

    private static void assertClose(String what, double expected, double actual) {
        if (Math.abs(expected - actual) > 1e-9) {
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        }
    }
}
