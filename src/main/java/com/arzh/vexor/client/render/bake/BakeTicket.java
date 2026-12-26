package com.arzh.vexor.client.render.bake;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Cancellation handle for one accepted bake request.
 *
 * <p>State machine: QUEUED -&gt; RUNNING -&gt; DONE / FAILED, or
 * QUEUED/RUNNING -&gt; CANCELLED. Cancelling a queued ticket removes it from
 * the queue and delivers a {@link BakeOutcome.Cancelled} on the calling
 * thread; cancelling a running ticket sets a flag the mesher can poll and
 * the worker discards the result, delivering Cancelled instead. Delivery is
 * exactly-once regardless of which path wins the race.
 */
public final class BakeTicket {

    public enum State {QUEUED, RUNNING, DONE, FAILED, CANCELLED}

    private final SectionRef section;
    private final List<Consumer<BakeOutcome>> listeners = new CopyOnWriteArrayList<>();
    private volatile BakeOutcome deliveredOutcome;
    private final AtomicReference<State> state = new AtomicReference<>(State.QUEUED);
    private final AtomicBoolean delivered = new AtomicBoolean(false);
    private volatile Runnable queueRemoval;

    BakeTicket(SectionRef section, Consumer<BakeOutcome> listener) {
        this.section = section;
        if (listener != null) listeners.add(listener);
    }

    public SectionRef section() {
        return section;
    }

    public State state() {
        return state.get();
    }

    public boolean cancellationRequested() {
        return state.get() == State.CANCELLED;
    }

    /**
     * Request cancellation. Returns true if this call moved the ticket to
     * CANCELLED (queued or running); false if it had already finished.
     */
    public boolean cancel() {
        while (true) {
            State current = state.get();
            if (current == State.DONE || current == State.FAILED
                    || current == State.CANCELLED) {
                return false;
            }
            if (state.compareAndSet(current, State.CANCELLED)) {
                if (current == State.QUEUED) {
                    Runnable removal = queueRemoval;
                    if (removal != null) {
                        removal.run();
                    }
                    deliver(new BakeOutcome.Cancelled(section));
                }
                // RUNNING: worker observes CANCELLED and delivers.
                return true;
            }
        }
    }

    void onQueued(Runnable removal) {
        this.queueRemoval = removal;
    }

    /** Worker claim: QUEUED -> RUNNING. False if cancelled first. */
    boolean tryStart() {
        return state.compareAndSet(State.QUEUED, State.RUNNING);
    }

    void finish(BakeOutcome outcome) {
        State terminal = outcome instanceof BakeOutcome.Meshed ? State.DONE
                : outcome instanceof BakeOutcome.VanillaFallback ? State.FAILED
                : State.CANCELLED;
        // A cancel that landed while running wins over the computed outcome.
        if (state.get() == State.CANCELLED) {
            deliver(new BakeOutcome.Cancelled(section));
            return;
        }
        state.set(terminal);
        deliver(outcome);
    }

    void addListener(Consumer<BakeOutcome> listener) {
        if (listener == null) return;
        for (Consumer<BakeOutcome> existing : listeners) if (existing == listener) return;
        listeners.add(listener);
        BakeOutcome outcome = deliveredOutcome;
        if (outcome != null) {
            try { listener.accept(outcome); } catch (Throwable ignored) {}
        }
    }

    private void deliver(BakeOutcome outcome) {
        if (delivered.compareAndSet(false, true)) {
            deliveredOutcome = outcome;
            for (Consumer<BakeOutcome> listener : listeners) {
                try { listener.accept(outcome); } catch (Throwable ignored) {}
            }
        }
    }
}
