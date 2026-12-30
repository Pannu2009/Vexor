package com.arzh.vexor.workload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java tests for the shared bounded scheduler: priority order,
 * backpressure, cancellation, the deferred gate, delay, metrics, shutdown.
 * Single-worker schedulers + a blocking first task make order deterministic.
 */
@Timeout(30)
class TaskSchedulerTest {

    private TaskScheduler scheduler;

    @AfterEach
    void tearDown() throws Exception {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler.awaitTermination(5, TimeUnit.SECONDS);
        }
        ExecutorManager.shutdownShared();
    }

    private TaskScheduler newScheduler(int workers, int capacity, BackpressurePolicy policy) {
        scheduler = new TaskScheduler(new SchedulerConfig(workers, capacity, policy, "test-work"));
        return scheduler;
    }

    /** Occupies one worker until the returned latch is counted down. */
    private CountDownLatch blockWorker(TaskScheduler s) throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        s.submit("blocker", TaskPriority.HIGH, () -> {
            started.countDown();
            try { release.await(10, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS), "blocker never started");
        return release;
    }

    @Test
    void runsInPriorityOrderFifoWithinPriority() throws Exception {
        TaskScheduler s = newScheduler(1, 64, BackpressurePolicy.REJECT);
        CountDownLatch release = blockWorker(s);
        List<String> order = new CopyOnWriteArrayList<>();
        s.submit("low", TaskPriority.LOW, () -> order.add("low"));
        s.submit("deferred", TaskPriority.DEFERRED, () -> order.add("deferred"));
        s.submit("normal-1", TaskPriority.NORMAL, () -> order.add("normal-1"));
        s.submit("high", TaskPriority.HIGH, () -> order.add("high"));
        s.submit("normal-2", TaskPriority.NORMAL, () -> order.add("normal-2"));
        release.countDown();
        s.shutdown();
        assertTrue(s.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(List.of("high", "normal-1", "normal-2", "low", "deferred"), order);
    }

    @Test
    void rejectPolicyRefusesOverflowWithoutThrowing() throws Exception {
        TaskScheduler s = newScheduler(1, 2, BackpressurePolicy.REJECT);
        CountDownLatch release = blockWorker(s);
        TaskHandle<Void> a = s.submit("a", () -> { });
        TaskHandle<Void> b = s.submit("b", () -> { });
        TaskHandle<Void> overflow = s.submit("overflow", () -> { });
        assertEquals(TaskState.REJECTED, overflow.state());
        assertTrue(overflow.isDone());
        release.countDown();
        assertTrue(a.await(5, TimeUnit.SECONDS));
        assertTrue(b.await(5, TimeUnit.SECONDS));
        SchedulerMetrics metrics = s.metrics();
        assertEquals(1, metrics.rejected());
        assertEquals(4, metrics.submitted()); // blocker + a + b + overflow
        assertEquals(3, metrics.completed());
    }

    @Test
    void dropLowestPolicyEvictsLowPriorityForHigh() throws Exception {
        TaskScheduler s = newScheduler(1, 2, BackpressurePolicy.DROP_LOWEST_PRIORITY);
        CountDownLatch release = blockWorker(s);
        AtomicBoolean lowRan = new AtomicBoolean();
        TaskHandle<Void> low = s.submit("low", TaskPriority.LOW, () -> lowRan.set(true));
        s.submit("normal", TaskPriority.NORMAL, () -> { });
        TaskHandle<Void> high = s.submit("high", TaskPriority.HIGH, () -> { });
        assertEquals(TaskState.DROPPED, low.state());
        // A LOW task cannot evict anything when the queue is full of better work.
        TaskHandle<Void> anotherLow = s.submit("low-2", TaskPriority.LOW, () -> { });
        assertEquals(TaskState.REJECTED, anotherLow.state());
        release.countDown();
        assertTrue(high.await(5, TimeUnit.SECONDS));
        assertFalse(lowRan.get());
        assertEquals(1, s.metrics().dropped());
        assertEquals(1, s.metrics().rejected());
    }

    @Test
    void callerRunsPolicyRunsOverflowOnSubmittingThread() throws Exception {
        TaskScheduler s = newScheduler(1, 1, BackpressurePolicy.CALLER_RUNS);
        CountDownLatch release = blockWorker(s);
        s.submit("queued", () -> { });
        String caller = Thread.currentThread().getName();
        List<String> ranOn = new CopyOnWriteArrayList<>();
        TaskHandle<Void> overflow = s.submit("overflow", () -> ranOn.add(Thread.currentThread().getName()));
        assertEquals(TaskState.COMPLETED, overflow.state());
        assertEquals(List.of(caller), ranOn);
        release.countDown();
    }

    @Test
    void cancelQueuedTaskPreventsRun() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        CountDownLatch release = blockWorker(s);
        AtomicBoolean ran = new AtomicBoolean();
        TaskHandle<Void> victim = s.submit("victim", () -> ran.set(true));
        assertTrue(victim.cancel(false));
        assertEquals(TaskState.CANCELLED, victim.state());
        assertFalse(victim.cancel(false), "second cancel is a no-op");
        release.countDown();
        s.shutdown();
        assertTrue(s.awaitTermination(5, TimeUnit.SECONDS));
        assertFalse(ran.get());
        assertEquals(1, s.metrics().cancelled());
    }

    @Test
    void cancelRunningTaskInterruptsIt() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        CountDownLatch started = new CountDownLatch(1);
        TaskHandle<Void> sleeper = s.submit("sleeper", () -> {
            started.countDown();
            try { Thread.sleep(30_000); }
            catch (InterruptedException e) { throw new RuntimeException(e); }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertFalse(sleeper.cancel(false), "no interrupt without mayInterrupt");
        assertTrue(sleeper.cancel(true));
        assertTrue(sleeper.await(5, TimeUnit.SECONDS));
        assertEquals(TaskState.CANCELLED, sleeper.state());
    }

    @Test
    void deferredGatePausesAndResumesDeferredWork() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        s.setDeferredEnabled(false);
        AtomicBoolean ran = new AtomicBoolean();
        TaskHandle<Void> deferred = s.submit("deferred", TaskPriority.DEFERRED, () -> ran.set(true));
        TaskHandle<Void> normal = s.submit("normal", TaskPriority.NORMAL, () -> { });
        assertTrue(normal.await(5, TimeUnit.SECONDS));
        assertEquals(TaskState.QUEUED, deferred.state());
        assertFalse(ran.get());
        assertEquals(1, s.metrics().queued(TaskPriority.DEFERRED));
        s.setDeferredEnabled(true);
        assertTrue(deferred.await(5, TimeUnit.SECONDS));
        assertTrue(ran.get());
    }

    @Test
    void failingTaskIsIsolatedAndRecorded() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        TaskHandle<Void> bad = s.submit("bad", () -> { throw new IllegalStateException("boom"); });
        TaskHandle<Integer> good = s.submitCallable("good", TaskPriority.NORMAL, () -> 42);
        assertTrue(bad.await(5, TimeUnit.SECONDS));
        assertTrue(good.await(5, TimeUnit.SECONDS));
        assertEquals(TaskState.FAILED, bad.state());
        assertEquals("boom", bad.failure().getMessage());
        assertEquals(TaskState.COMPLETED, good.state());
        assertEquals(Integer.valueOf(42), good.result());
        assertEquals(1, s.metrics().failed());
        assertEquals(1, s.metrics().completed());
    }

    @Test
    void delayedTaskRunsAfterDelayNotBefore() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        long started = System.nanoTime();
        TaskHandle<Void> delayed = s.schedule("delayed", TaskPriority.NORMAL,
                () -> { }, 250, TimeUnit.MILLISECONDS);
        TaskHandle<Void> immediate = s.submit("immediate", TaskPriority.LOW, () -> { });
        assertTrue(immediate.await(5, TimeUnit.SECONDS), "immediate work must not wait for delayed");
        assertTrue(delayed.await(5, TimeUnit.SECONDS));
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        assertTrue(elapsedMillis >= 200, "delayed task ran too early: " + elapsedMillis + "ms");
    }

    @Test
    void shutdownDrainsAndRejectsNewWork() throws Exception {
        TaskScheduler s = newScheduler(2, 8, BackpressurePolicy.REJECT);
        TaskHandle<Void> a = s.submit("a", () -> { });
        s.shutdown();
        s.shutdown(); // idempotent
        TaskHandle<Void> late = s.submit("late", () -> { });
        assertEquals(TaskState.REJECTED, late.state());
        assertTrue(a.await(5, TimeUnit.SECONDS));
        assertTrue(s.awaitTermination(5, TimeUnit.SECONDS));
        assertTrue(s.metrics().shutdown());
    }

    @Test
    void shutdownNowCancelsQueuedWork() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        CountDownLatch release = blockWorker(s);
        TaskHandle<Void> queued = s.submit("queued", () -> { });
        List<TaskHandle<?>> neverRan = s.shutdownNow();
        assertEquals(TaskState.CANCELLED, queued.state());
        assertEquals(1, neverRan.size());
        release.countDown();
        assertTrue(s.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test
    void cancelQueuedByPriorityOnlyHitsThatPriority() throws Exception {
        TaskScheduler s = newScheduler(1, 8, BackpressurePolicy.REJECT);
        CountDownLatch release = blockWorker(s);
        TaskHandle<Void> low = s.submit("low", TaskPriority.LOW, () -> { });
        TaskHandle<Void> normal = s.submit("normal", TaskPriority.NORMAL, () -> { });
        assertEquals(1, s.cancelQueued(TaskPriority.LOW));
        assertEquals(TaskState.CANCELLED, low.state());
        release.countDown();
        assertTrue(normal.await(5, TimeUnit.SECONDS));
        assertEquals(TaskState.COMPLETED, normal.state());
    }

    @Test
    void executorManagerSharedGuardAndLifecycle() throws Exception {
        assertTrue(ExecutorManager.initShared(
                new SchedulerConfig(1, 4, BackpressurePolicy.REJECT, "test-shared"), null));
        assertFalse(ExecutorManager.initShared(
                new SchedulerConfig(1, 4, BackpressurePolicy.REJECT, "test-other"), null),
                "second initShared must lose to the existing manager");
        TaskHandle<Void> task = ExecutorManager.shared().scheduler().submit("x", () -> { });
        assertTrue(task.await(5, TimeUnit.SECONDS));
        ExecutorManager.shutdownShared();
        ExecutorManager.shutdownShared(); // idempotent

        ExecutorManager manager = new ExecutorManager(
                new SchedulerConfig(1, 4, BackpressurePolicy.REJECT, "test-mgr"));
        assertEquals(0, manager.metrics().submitted(), "metrics must not force creation");
        manager.shutdown();
        assertThrows(IllegalStateException.class, manager::scheduler);
    }

    @Test
    void configValidation() {
        assertThrows(IllegalArgumentException.class,
                () -> new SchedulerConfig(0, 4, BackpressurePolicy.REJECT, "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new SchedulerConfig(1, 0, BackpressurePolicy.REJECT, "x"));
        SchedulerConfig defaults = SchedulerConfig.defaults();
        assertTrue(defaults.workerCount() >= 2 && defaults.workerCount() <= 4);
        assertTrue(defaults.queueCapacity() > 0);
    }
}
