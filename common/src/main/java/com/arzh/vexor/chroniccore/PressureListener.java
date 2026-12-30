package com.arzh.vexor.chroniccore;

/**
 * State-change callback for any module that wants to react to memory
 * pressure on its own (ChronicTick budget tightening, ChronicLoad
 * gating, ChronicStream eviction...).
 *
 * <p>Thread-affinity: callbacks arrive on the ChronicBrain sampler
 * thread and must be non-blocking. A throwing listener is isolated:
 * it is logged and the remaining listeners still run.
 */
@FunctionalInterface
public interface PressureListener {

    void onPressureChange(PressureState from, PressureState to,
                          MetricsSnapshot snapshot, int score);
}
