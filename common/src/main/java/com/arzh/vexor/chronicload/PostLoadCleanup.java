package com.arzh.vexor.chronicload;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Post-load scratch-release hook: the one call a host makes when a
 * load/reload phase finishes, so temporary buffers and caches are
 * thrown away instead of sitting in RAM until the next phase.
 *
 * <p>Register one release action per scratch owner (a scheduler's
 * {@link BoundedLoadScheduler#onLoadComplete()}, a {@link PhaseScope}
 * close, clearing a parse cache, ...), then call
 * {@link #onLoadComplete()} at each phase boundary. Actions stay
 * registered across phases — a reload re-runs the same releases.
 *
 * <ul>
 *   <li><b>Fail-open:</b> a throwing action never blocks the rest and
 *       never propagates; the returned {@link Report} counts failures
 *       so the host can log them. Cleanup must not break loading.</li>
 *   <li><b>Lifecycle-safe:</b> repeatable and idempotent for actions
 *       that are; an action registered <em>during</em> a run waits for
 *       the next phase boundary instead of running half-registered.</li>
 *   <li><b>Scratch only:</b> this hook drops references to temporary
 *       data. It never deletes authoritative data and never calls
 *       {@code System.gc} — freed scratch is ordinary garbage.</li>
 * </ul>
 * Not thread-safe by design: confine to the host's loading/owner
 * thread, matching {@link BoundedLoadScheduler}.
 */
public final class PostLoadCleanup {

    /** Outcome of one {@link #onLoadComplete()} run. */
    public record Report(int actionsRun, int actionsFailed) {}

    private final List<Runnable> actions = new ArrayList<>();

    /** Register a scratch-release action for every phase boundary. */
    public void register(Runnable release) {
        actions.add(Objects.requireNonNull(release, "release"));
    }

    /** Register a scheduler's post-load dedup-index release. */
    public void registerScheduler(BoundedLoadScheduler<?, ?> scheduler) {
        Objects.requireNonNull(scheduler, "scheduler");
        register(scheduler::onLoadComplete);
    }

    public int registeredActions() { return actions.size(); }

    /** Forget all actions (host teardown; does not run them). */
    public void clear() { actions.clear(); }

    /**
     * Run every registered release once, in registration order.
     * Never throws.
     */
    public Report onLoadComplete() {
        // Snapshot: actions may register/unregister during the run;
        // those changes apply from the next phase boundary.
        List<Runnable> run = new ArrayList<>(actions);
        int failed = 0;
        for (Runnable action : run) {
            try {
                action.run();
            } catch (Throwable t) {
                failed++; // fail-open: remaining scratch still released
            }
        }
        return new Report(run.size(), failed);
    }
}
