package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.MetricsSnapshot;

/**
 * Where ChronicBrain gets its samples. {@link PressureSampler} is the
 * real MXBean implementation; tests inject scripted snapshots.
 * Observe-only by contract: sampling must never mutate game state.
 */
@FunctionalInterface
public interface MetricsSource {

    MetricsSnapshot sample(long nowMs);
}
