package com.arzh.vexor.dynamicfix.util;

import net.minecraft.util.thread.ProcessorMailbox;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Single low-priority worker. Work submitted from the worker itself runs
 * inline instead of queueing behind itself, except mailbox tasks, which
 * must always go through the queue to keep their ordering guarantees.
 */
public class SingleThreadedWorkerService extends AbstractExecutorService {
    private final AtomicReference<Thread> workerThread = new AtomicReference<>();
    private final ExecutorService backing;

    public SingleThreadedWorkerService() {
        this.backing = Executors.newSingleThreadExecutor(task -> {
            Thread worker = new Thread(task, "Worker-Main");
            worker.setPriority(Thread.MIN_PRIORITY);
            this.workerThread.set(worker);
            return worker;
        });
    }

    @Override
    public void execute(@NotNull Runnable command) {
        boolean alreadyOnWorker = Thread.currentThread() == this.workerThread.get();
        if (alreadyOnWorker && !(command instanceof ProcessorMailbox<?>)) {
            command.run();
        } else {
            this.backing.execute(command);
        }
    }

    @Override
    public void shutdown() {
        this.backing.shutdown();
    }

    @NotNull
    @Override
    public List<Runnable> shutdownNow() {
        return this.backing.shutdownNow();
    }

    @Override
    public boolean isShutdown() {
        return this.backing.isShutdown();
    }

    @Override
    public boolean isTerminated() {
        return this.backing.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, @NotNull TimeUnit unit) throws InterruptedException {
        return this.backing.awaitTermination(timeout, unit);
    }
}
