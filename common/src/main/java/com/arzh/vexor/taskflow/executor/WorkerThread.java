package com.arzh.vexor.taskflow.executor;

import java.util.Objects;

/**
 * A pool worker: runs an optional prologue once, then repeatedly waits
 * for work and drains the queue. Normally created only by
 * {@link ExecutorManager}.
 */
public class WorkerThread extends Thread {

    private final ExecutorManager executorManager;
    private final Runnable threadPrologue;
    private volatile boolean shutdown;
    private volatile boolean waiting;

    public WorkerThread(ExecutorManager executorManager, Runnable threadPrologue) {
        this.executorManager = Objects.requireNonNull(executorManager, "executorManager");
        this.threadPrologue = threadPrologue;
    }

    @Override
    public void run() {
        if (this.threadPrologue != null) {
            try {
                this.threadPrologue.run();
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
        while (!this.shutdown && !this.executorManager.isShutdown()) {
            this.waiting = true;
            try {
                this.executorManager.waitObj.acquire();
            } catch (InterruptedException e) {
                if (this.shutdown || this.executorManager.isShutdown()) {
                    break;
                }
                continue;
            } finally {
                this.waiting = false;
            }
            // Clear any shutdown interrupt that landed after waking so
            // task code does not observe a spurious interrupt status.
            Thread.interrupted();
            Task task;
            while (!this.shutdown && !this.executorManager.isShutdown()
                    && (task = this.executorManager.doDequeueFIFO()) != null) {
                this.executorManager.executeTask0(task);
            }
        }
    }

    /** Ask this worker to exit after its current task. */
    public void shutdown() {
        this.shutdown = true;
        this.executorManager.waitObj.release();
        if (this.waiting) {
            this.interrupt();
        }
    }
}
