package com.arzh.vexor.taskflow.executor;

import java.util.Objects;

/**
 * Dedicated lane for priority-0 tasks only, in addition to the regular
 * workers (which also take priority-0 work).
 */
public class UrgentWorkerThread extends Thread {

    private final ExecutorManager executorManager;
    private volatile boolean shutdown;
    private volatile boolean waiting;

    UrgentWorkerThread(ExecutorManager executorManager) {
        this.executorManager = Objects.requireNonNull(executorManager, "executorManager");
    }

    @Override
    public void run() {
        while (!this.shutdown && !this.executorManager.isShutdown()) {
            this.waiting = true;
            try {
                this.executorManager.urgentWakeup.acquire();
            } catch (InterruptedException e) {
                if (this.shutdown || this.executorManager.isShutdown()) {
                    break;
                }
                continue;
            } finally {
                this.waiting = false;
            }
            Thread.interrupted();
            Task task;
            while (!this.shutdown && !this.executorManager.isShutdown()
                    && (task = this.executorManager.doDequeueAtPriority(0)) != null) {
                this.executorManager.executeTask0(task);
            }
        }
    }

    /** Ask this thread to exit after its current task. */
    public void shutdown() {
        this.shutdown = true;
        this.executorManager.urgentWakeup.release();
        if (this.waiting) {
            this.interrupt();
        }
    }
}
