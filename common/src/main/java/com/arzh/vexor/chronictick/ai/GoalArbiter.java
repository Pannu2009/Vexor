package com.arzh.vexor.chronictick.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic goal selection (spec section 5.1): among usable goals, lower
 * priority value wins, ties keep the caller's original order, and a goal is
 * accepted only if its mutex mask is disjoint from goals already accepted
 * and from masks blocked by goals that keep running.
 *
 * <p>This class only arbitrates between already-evaluated candidates. It
 * never delays, staggers, or reorders evaluation across ticks, so decision
 * ticks cannot shift.
 */
public final class GoalArbiter {

    public record Candidate(int goalId, int priority, long mutexMask, boolean usable) {
    }

    private record Indexed(Candidate candidate, int index) {
    }

    private GoalArbiter() {
    }

    /**
     * Returns accepted goal ids in acceptance order.
     *
     * @param blockedMask mutex bits held by goals that are not candidates
     *                    this tick but keep running
     */
    public static List<Integer> select(List<Candidate> candidates, long blockedMask) {
        Objects.requireNonNull(candidates, "candidates");
        List<Indexed> ordered = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            ordered.add(new Indexed(Objects.requireNonNull(candidates.get(i), "candidate"), i));
        }
        ordered.sort(Comparator
                .comparingInt((Indexed entry) -> entry.candidate().priority())
                .thenComparingInt(Indexed::index));

        List<Integer> accepted = new ArrayList<>();
        long heldMask = blockedMask;
        for (Indexed entry : ordered) {
            Candidate candidate = entry.candidate();
            if (!candidate.usable()) {
                continue;
            }
            if ((candidate.mutexMask() & heldMask) != 0L) {
                continue;
            }
            heldMask |= candidate.mutexMask();
            accepted.add(candidate.goalId());
        }
        return List.copyOf(accepted);
    }
}
