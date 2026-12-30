package com.arzh.vexor.taskflow.scheduler;

import com.arzh.vexor.taskflow.util.Assertions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A reference count with idle listeners. Persistent listeners run every
 * time the count falls to zero; one-shot listeners run on the next fall
 * only. Either kind runs immediately if the count is already zero.
 * Listeners run outside this counter's monitor, in registration order.
 */
public class BusyRefCounter {

    private int counter;
    private final List<Runnable> listeners = new ArrayList<>();
    private final List<Runnable> onceListeners = new ArrayList<>();

    public synchronized boolean isBusy() {
        return this.counter > 0;
    }

    synchronized int count() {
        return this.counter;
    }

    public void addListener(Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        boolean runNow;
        synchronized (this) {
            this.listeners.add(runnable);
            runNow = this.counter == 0;
        }
        if (runNow) {
            runnable.run();
        }
    }

    public void addListenerOnce(Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        boolean runNow;
        synchronized (this) {
            runNow = this.counter == 0;
            if (!runNow) {
                this.onceListeners.add(runnable);
            }
        }
        if (runNow) {
            runnable.run();
        }
    }

    public synchronized void incrementRefCount() {
        this.counter++;
    }

    public void decrementRefCount() {
        List<Runnable> toRun = null;
        synchronized (this) {
            Assertions.assertTrue(this.counter > 0, "BusyRefCounter underflow");
            this.counter--;
            if (this.counter == 0) {
                toRun = new ArrayList<>(this.listeners.size() + this.onceListeners.size());
                toRun.addAll(this.listeners);
                toRun.addAll(this.onceListeners);
                this.onceListeners.clear();
            }
        }
        if (toRun != null) {
            for (Runnable runnable : toRun) {
                runnable.run();
            }
        }
    }
}
