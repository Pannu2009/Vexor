package com.arzh.vexor.feature.adaptive;

/**
 * Pure hardware + mod-count scoring for adaptive defaults.
 *
 * <p>This class only scores; it reads no system properties, touches no game
 * state, and applies no settings. Callers detect the hardware, pass plain
 * numbers in, and decide what a tier means for their own feature. The same
 * inputs always produce the same result.
 *
 * <h2>The scale (Vexor's own, not a benchmark)</h2>
 * Capability is scored out of 100 from three weighted parts, each mapped by
 * piecewise-linear interpolation between the anchor points below and rounded
 * to the nearest point:
 *
 * <pre>
 * CPU, max 35      logical cores:  1-&gt;4, 2-&gt;9, 4-&gt;18, 6-&gt;24, 8-&gt;29,
 *                                   12-&gt;32, 16-&gt;34, 24+-&gt;35
 * Memory, max 35   allocated MB:   1024-&gt;2, 2048-&gt;6, 4096-&gt;13, 6144-&gt;19,
 *                                   8192-&gt;24, 12288-&gt;29, 16384-&gt;32,
 *                                   24576-&gt;34, 32768+-&gt;35
 * GPU, max 30      VRAM MB:        256-&gt;2, 512-&gt;4, 1024-&gt;8, 2048-&gt;13,
 *                                   4096-&gt;19, 6144-&gt;23, 8192-&gt;26,
 *                                   12288-&gt;28, 16384+-&gt;30
 * </pre>
 *
 * <p>Memory means memory actually available to the game (for example the
 * max heap), not total system RAM: a 32 GB machine launching with a 2 GB
 * heap is, for this purpose, a 2 GB machine. Core count is logical
 * processors, since that is what a caller can portably detect; it says
 * nothing about per-core speed, which is why CPU is only 35 of the 100.
 *
 * <p>Mod count is a load, not a capability, so it is subtracted rather than
 * blended in. The penalty is capped at 40 so a huge pack on strong hardware
 * still scores above the same pack on weak hardware:
 *
 * <pre>
 * Mod-load penalty, max 40   mods: 0-&gt;0, 10-&gt;1, 25-&gt;3, 50-&gt;6, 100-&gt;11,
 *                                   150-&gt;16, 200-&gt;20, 300-&gt;27, 400-&gt;33,
 *                                   500-&gt;38, 750+-&gt;40
 * </pre>
 *
 * <p>{@code effectiveScore = clamp(capabilityScore - modLoadPenalty, 0, 100)}
 * and the tier is read off the effective score:
 *
 * <pre>
 *   0-19 CONSTRAINED   20-39 LOW   40-59 BALANCED   60-79 HIGH   80-100 ULTRA
 * </pre>
 *
 * <h2>Unknown hardware</h2>
 * A value of {@code <= 0} for cores, memory, or VRAM means "could not
 * detect", not "zero". Unknown parts score a neutral half of their weight
 * (CPU 17, memory 17, GPU 15) so missing detection alone never forces the
 * lowest tier, and {@link Result#incompleteInputs()} flags that the score is
 * partly an estimate. A negative mod count is treated as 0.
 */
public final class AdaptiveLogic {
    public static final int MAX_CPU_SCORE = 35;
    public static final int MAX_MEMORY_SCORE = 35;
    public static final int MAX_GPU_SCORE = 30;
    public static final int MAX_CAPABILITY_SCORE =
            MAX_CPU_SCORE + MAX_MEMORY_SCORE + MAX_GPU_SCORE; // 100
    public static final int MAX_MOD_LOAD_PENALTY = 40;

    /** Neutral half-weight scores used when a part cannot be detected. */
    public static final int UNKNOWN_CPU_SCORE = 17;
    public static final int UNKNOWN_MEMORY_SCORE = 17;
    public static final int UNKNOWN_GPU_SCORE = 15;

    // Anchor tables: {input, score} pairs, ascending by input.
    private static final double[][] CPU_ANCHORS = {
            {1, 4}, {2, 9}, {4, 18}, {6, 24}, {8, 29}, {12, 32}, {16, 34}, {24, 35}};
    private static final double[][] MEMORY_ANCHORS = {
            {1024, 2}, {2048, 6}, {4096, 13}, {6144, 19}, {8192, 24},
            {12288, 29}, {16384, 32}, {24576, 34}, {32768, 35}};
    private static final double[][] GPU_ANCHORS = {
            {256, 2}, {512, 4}, {1024, 8}, {2048, 13}, {4096, 19},
            {6144, 23}, {8192, 26}, {12288, 28}, {16384, 30}};
    private static final double[][] MOD_ANCHORS = {
            {0, 0}, {10, 1}, {25, 3}, {50, 6}, {100, 11}, {150, 16},
            {200, 20}, {300, 27}, {400, 33}, {500, 38}, {750, 40}};

    /** Tier read off the effective (post-penalty) score; see class doc. */
    public enum Tier {
        CONSTRAINED, LOW, BALANCED, HIGH, ULTRA
    }

    /**
     * Full score breakdown, so a caller can show or log <em>why</em> a tier
     * was picked instead of only the final number.
     *
     * @param cpuScore         0..{@link #MAX_CPU_SCORE}
     * @param memoryScore      0..{@link #MAX_MEMORY_SCORE}
     * @param gpuScore         0..{@link #MAX_GPU_SCORE}
     * @param capabilityScore  cpu + memory + gpu, 0..100, before mod load
     * @param modLoadPenalty   0..{@link #MAX_MOD_LOAD_PENALTY}
     * @param effectiveScore   capability minus penalty, clamped to 0..100
     * @param tier             tier for {@code effectiveScore}
     * @param incompleteInputs true when any hardware part was unknown
     *                         ({@code <= 0}) and scored neutrally
     */
    public record Result(int cpuScore, int memoryScore, int gpuScore,
                         int capabilityScore, int modLoadPenalty,
                         int effectiveScore, Tier tier,
                         boolean incompleteInputs) {}

    private AdaptiveLogic() {}

    /**
     * Score one machine running one pack.
     *
     * @param logicalCores      logical processors, or {@code <= 0} if unknown
     * @param allocatedMemoryMb memory available to the game in MB (e.g. max
     *                          heap), or {@code <= 0} if unknown
     * @param vramMb            GPU video memory in MB, or {@code <= 0} if
     *                          unknown (common on integrated graphics)
     * @param modCount          loaded mod count; negative counts as 0
     */
    public static Result evaluate(int logicalCores, long allocatedMemoryMb,
                                  long vramMb, int modCount) {
        int cpu = cpuScore(logicalCores);
        int memory = memoryScore(allocatedMemoryMb);
        int gpu = gpuScore(vramMb);
        int capability = cpu + memory + gpu;
        int penalty = modLoadPenalty(modCount);
        int effective = clamp(capability - penalty, 0, MAX_CAPABILITY_SCORE);
        boolean incomplete = logicalCores <= 0 || allocatedMemoryMb <= 0 || vramMb <= 0;
        return new Result(cpu, memory, gpu, capability, penalty, effective,
                tierForScore(effective), incomplete);
    }

    /** CPU part of the scale; {@code <= 0} cores is unknown, scored neutral. */
    public static int cpuScore(int logicalCores) {
        if (logicalCores <= 0) return UNKNOWN_CPU_SCORE;
        return interpolate(CPU_ANCHORS, logicalCores);
    }

    /** Memory part of the scale; {@code <= 0} MB is unknown, scored neutral. */
    public static int memoryScore(long allocatedMemoryMb) {
        if (allocatedMemoryMb <= 0) return UNKNOWN_MEMORY_SCORE;
        return interpolate(MEMORY_ANCHORS, allocatedMemoryMb);
    }

    /** GPU part of the scale; {@code <= 0} MB VRAM is unknown, scored neutral. */
    public static int gpuScore(long vramMb) {
        if (vramMb <= 0) return UNKNOWN_GPU_SCORE;
        return interpolate(GPU_ANCHORS, vramMb);
    }

    /** Mod-load penalty, 0..{@link #MAX_MOD_LOAD_PENALTY}; negative is 0 mods. */
    public static int modLoadPenalty(int modCount) {
        if (modCount <= 0) return 0;
        return interpolate(MOD_ANCHORS, modCount);
    }

    /** Tier for an effective score; out-of-range scores clamp to the ends. */
    public static Tier tierForScore(int effectiveScore) {
        int score = clamp(effectiveScore, 0, MAX_CAPABILITY_SCORE);
        if (score >= 80) return Tier.ULTRA;
        if (score >= 60) return Tier.HIGH;
        if (score >= 40) return Tier.BALANCED;
        if (score >= 20) return Tier.LOW;
        return Tier.CONSTRAINED;
    }

    /**
     * Piecewise-linear interpolation over ascending anchors. Below the first
     * anchor the line runs from the origin to that anchor; above the last
     * anchor the score is capped at the last anchor's score.
     */
    private static int interpolate(double[][] anchors, double input) {
        double prevInput = 0.0;
        double prevScore = 0.0;
        for (double[] anchor : anchors) {
            if (input <= anchor[0]) {
                double span = anchor[0] - prevInput;
                double fraction = span == 0.0 ? 1.0 : (input - prevInput) / span;
                return (int) Math.round(prevScore + fraction * (anchor[1] - prevScore));
            }
            prevInput = anchor[0];
            prevScore = anchor[1];
        }
        return (int) Math.round(prevScore);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
