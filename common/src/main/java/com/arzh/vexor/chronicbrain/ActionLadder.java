package com.arzh.vexor.chronicbrain;

import com.arzh.vexor.chroniccore.ChronicLog;
import com.arzh.vexor.chroniccore.DistanceCap;
import com.arzh.vexor.chroniccore.MemoryTrimmer;
import com.arzh.vexor.chroniccore.MeshingGate;
import com.arzh.vexor.chroniccore.PressureState;

import java.util.List;

/**
 * Ordered, cheapest-first, fully reversible actions per state.
 * Applying a state re-asserts that state's whole layer, so stepping
 * down one state lifts exactly one layer of caps. Every module call
 * is isolated: a throwing module is logged and skipped, the rest of
 * the ladder still runs. No {@code System.gc()} anywhere — the JVM
 * knows better, per the ChronicBrain design.
 */
final class ActionLadder {

    static final String MODULE = "ChronicBrain";

    private final List<MemoryTrimmer> trimmers;
    private final List<MeshingGate> meshingGates;
    private final List<DistanceCap> distanceCaps;
    private final ChronicLog log;

    ActionLadder(List<MemoryTrimmer> trimmers, List<MeshingGate> meshingGates,
                 List<DistanceCap> distanceCaps, ChronicLog log) {
        this.trimmers = List.copyOf(trimmers);
        this.meshingGates = List.copyOf(meshingGates);
        this.distanceCaps = List.copyOf(distanceCaps);
        this.log = log;
    }

    void apply(PressureState state) {
        switch (state) {
            case NORMAL -> {
                trimAll(1.0);
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-resume", () -> {
                        gate.setPausedExceptVisible(false);
                        gate.setPaused(false);
                        gate.setWorkerCap(MeshingGate.UNCAPPED);
                    });
                }
                for (DistanceCap cap : distanceCaps) {
                    guard("distance-clear", cap::clearCaps);
                }
            }
            case WATCH -> trimAll(0.75);
            case PRESSURE -> {
                trimAll(0.5);
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-worker-cap", () -> {
                        gate.setPausedExceptVisible(false);
                        gate.setPaused(false);
                        int workers = gate.workerCount();
                        gate.setWorkerCap(workers > 1 ? workers - 1 : 2);
                    });
                }
                capDistances(1, 0);
            }
            case CRITICAL -> {
                trimAll(0.4);
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-pause-except-visible",
                            () -> gate.setPausedExceptVisible(true));
                }
                capDistances(2, 1);
            }
            case EMERGENCY -> {
                for (MemoryTrimmer trimmer : trimmers) {
                    guard("clear-soft-caches",
                            trimmer::clearSoftCaches);
                }
                for (MeshingGate gate : meshingGates) {
                    guard("meshing-pause", () -> gate.setPaused(true));
                }
                capDistances(3, 2);
            }
        }
        try { log.info(MODULE, "action ladder applied state=" + state
                + " trimmers=" + trimmers.size()
                + " meshingGates=" + meshingGates.size()
                + " distanceCaps=" + distanceCaps.size()); } catch (Throwable ignored) {}
    }

    /** Best-effort restore used on fail-open disable. */
    void restoreAll() {
        apply(PressureState.NORMAL);
    }

    private void trimAll(double fraction) {
        for (MemoryTrimmer trimmer : trimmers) {
            guard("trim->" + fraction,
                    () -> trimmer.trimToFraction(fraction));
        }
    }

    private void capDistances(int entitySteps, int renderSteps) {
        for (DistanceCap cap : distanceCaps) {
            guard("distance-cap", () -> {
                cap.capEntityDistance(entitySteps);
                cap.capRenderDistance(renderSteps);
            });
        }
    }

    private void guard(String action, Runnable call) {
        try {
            call.run();
        } catch (RuntimeException e) {
            log.warn(MODULE, "action " + action + " failed, module skipped: " + e);
            log.recordThrowable(MODULE + ":" + action, e);
        }
    }
}
