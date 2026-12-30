package com.arzh.vexor.taskflow.structs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic thread tests: latches/futures with timeouts, never
 * sleep-then-assert. Pure-Java class (no MC imports) = testable as-is.
 */
@Timeout(30)
class OneTaskAtATimeExecutorTest {

    @Test
    void runsSeriallyInOrderExactlyOnceUnderContention() throws Exception {
        var pool = Executors.newFixedThreadPool(4);
        try {
            var exec = new OneTaskAtATimeExecutor(new ConcurrentLinkedQueue<>(), pool);
            int n = 500;
            List<Integer> order = Collections.synchronizedList(new ArrayList<>());
            AtomicInteger inFlight = new AtomicInteger();
            AtomicInteger maxInFlight = new AtomicInteger();
            CountDownLatch done = new CountDownLatch(n);
            // Single submitting thread => submission order is defined.
            for (int i = 0; i < n; i++) {
                int id = i;
                exec.execute(() -> {
                    maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
                    order.add(id);
                    inFlight.decrementAndGet();
                    done.countDown();
                });
            }
            assertTrue(done.await(20, TimeUnit.SECONDS), "tasks did not finish");
            assertEquals(1, maxInFlight.get(), "commands overlapped");
            for (int i = 0; i < n; i++) assertEquals(i, order.get(i), "out of order at " + i);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rejectedBackingExecutorStillRunsWork() {
        // Documented fallback: drain on the submitting thread, never lose work.
        var exec = new OneTaskAtATimeExecutor(new ConcurrentLinkedQueue<>(),
                r -> { throw new java.util.concurrent.RejectedExecutionException("full"); });
        AtomicInteger ran = new AtomicInteger();
        exec.execute(ran::incrementAndGet);
        assertEquals(1, ran.get());
    }
}
