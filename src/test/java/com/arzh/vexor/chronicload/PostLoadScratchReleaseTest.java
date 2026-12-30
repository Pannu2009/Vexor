package com.arzh.vexor.chronicload;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Post-load scratch release: finished loading work must not sit in the
 * dedup index for the rest of the session. Failed/cancelled scratch is
 * dropped automatically when the queue empties; done handles survive
 * until the host declares the phase over ({@code onLoadComplete}),
 * which ends dedup for them without touching caller-held handles or
 * queued/running work.
 */
@Timeout(30)
class PostLoadScratchReleaseTest {

    @Test
    void failedScratchAutoReleasedWhenQueueEmptiesDoneKeptForDedup() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        AtomicInteger runs = new AtomicInteger();
        var good = s.submit("good", () -> { runs.incrementAndGet(); return 1; });
        var bad = s.submit("bad", () -> { throw new IllegalStateException("x"); });
        assertEquals(2, s.drain());
        assertEquals(LoadState.FAILED, bad.state());
        assertTrue(bad.error().isPresent()); // caller-held handle untouched
        assertEquals(1, s.trackedHandles()); // only "good" retained
        // Dedup for the done key still serves the same handle, no rerun.
        assertSame(good, s.submit("good", () -> 99));
        assertEquals(1, runs.get());
        // Failed key resubmits fresh, exactly as before the release.
        var retry = s.submit("bad", () -> 5);
        assertNotSame(bad, retry);
        assertEquals(1, s.drain());
        assertEquals(Optional.of(5), retry.value());
        assertEquals(2, s.trackedHandles());
    }

    @Test
    void cancelledScratchReleasedOnNextDrainAndByReleaseScratch() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        s.submit("a", () -> 1);
        s.submit("b", () -> 2);
        assertTrue(s.cancel("b"));
        assertEquals(2, s.trackedHandles()); // not yet: queue not empty
        assertEquals(1, s.drain());          // empties -> auto-release
        assertEquals(1, s.trackedHandles());

        var s2 = new BoundedLoadScheduler<String, Integer>(8, 4);
        s2.submit("x", () -> 1);
        s2.submit("y", () -> 2);
        assertEquals(2, s2.cancelAllQueued());
        var rel = s2.releaseScratch();
        assertEquals(2, rel.cancelledDropped());
        assertEquals(0, rel.completedDropped());
        assertEquals(0, rel.retainedLive());
        assertEquals(0, s2.trackedHandles());
    }

    @Test
    void releaseScratchKeepsDoneHandlesAndStats() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        var done = s.submit("done", () -> 7);
        s.submit("bad", () -> { throw new RuntimeException("x"); });
        s.submit("later", () -> 9);
        assertEquals(2, s.pump(2)); // queue still holds "later": no auto-release
        var rel = s.releaseScratch();
        assertEquals(1, rel.failedDropped());
        assertEquals(0, rel.completedDropped());
        assertEquals(2, rel.retainedLive()); // done + queued
        assertSame(done, s.submit("done", () -> 0));
        var st = s.stats();
        assertEquals(1L, st.completed());
        assertEquals(1L, st.failed());
        assertEquals(1, s.drain());
    }

    @Test
    void onLoadCompleteDropsDoneEndsDedupKeepsCallerHandleAndQueued() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        AtomicInteger runs = new AtomicInteger();
        var done = s.submit("done", () -> { runs.incrementAndGet(); return 7; });
        assertEquals(1, s.drain());
        var queued = s.submit("next-phase", () -> 3);
        var rel = s.onLoadComplete();
        assertEquals(1, rel.completedDropped());
        assertEquals(1, rel.retainedLive()); // queued work retained
        assertEquals(1, s.trackedHandles());
        assertEquals(Optional.of(7), done.value()); // authoritative copy kept
        // Resubmitting the completed key loads fresh (reload semantics).
        var fresh = s.submit("done", () -> { runs.incrementAndGet(); return 8; });
        assertNotSame(done, fresh);
        assertEquals(2, s.drain());
        assertEquals(Optional.of(3), queued.value());
        assertEquals(Optional.of(8), fresh.value());
        assertEquals(2, runs.get());
        // Idempotent on an idle scheduler.
        assertEquals(2, s.onLoadComplete().totalDropped());
        assertEquals(0, s.onLoadComplete().totalDropped());
        assertEquals(0, s.trackedHandles());
    }

    @Test
    void onLoadCompleteDuringRunRetainsRunningHandle() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        s.submit("old", () -> 1);
        assertEquals(1, s.drain());
        var self = s.submit("self", () -> {
            var rel = s.onLoadComplete(); // reentrant, mid-load
            assertEquals(1, rel.completedDropped()); // "old"
            assertEquals(1, rel.retainedLive());     // running "self"
            return 42;
        });
        assertEquals(1, s.drain());
        assertEquals(LoadState.DONE, self.state());
        assertEquals(Optional.of(42), self.value());
        assertEquals(1, s.trackedHandles());
    }

    @Test
    void emptySchedulerReleasesAreNoOps() {
        var s = new BoundedLoadScheduler<String, Integer>(4, 2);
        assertEquals(0, s.releaseScratch().totalDropped());
        assertEquals(0, s.onLoadComplete().totalDropped());
        assertEquals(0, s.pump(1));
    }

    @Test
    void postLoadCleanupFailOpenRepeatableAndDeferredRegistration() {
        var cleanup = new PostLoadCleanup();
        List<String> ran = new ArrayList<>();
        cleanup.register(() -> ran.add("first"));
        cleanup.register(() -> { throw new RuntimeException("boom"); });
        cleanup.register(() -> { throw new AssertionError("error too"); });
        cleanup.register(() -> {
            ran.add("last");
            cleanup.register(() -> ran.add("late")); // next phase, not now
        });
        var report = cleanup.onLoadComplete(); // never throws
        assertEquals(4, report.actionsRun());
        assertEquals(2, report.actionsFailed());
        assertEquals(List.of("first", "last"), ran);
        // Repeatable: same actions run again on the next reload, plus
        // the one registered during the previous run.
        var second = cleanup.onLoadComplete();
        assertEquals(5, second.actionsRun());
        assertEquals(List.of("first", "last", "first", "last", "late"), ran);
        cleanup.clear();
        assertEquals(0, cleanup.registeredActions());
        assertEquals(0, cleanup.onLoadComplete().actionsRun());
    }

    @Test
    void postLoadCleanupReleasesSchedulerAndPhaseScopeScratch() {
        var s = new BoundedLoadScheduler<String, Integer>(8, 4);
        s.submit("a", () -> 1);
        s.submit("b", () -> { throw new RuntimeException("x"); });
        assertEquals(2, s.drain());
        List<String> released = new ArrayList<>();
        var scope = new PhaseScope("parse");
        scope.onRelease(() -> released.add("parse-tree"));
        var cleanup = new PostLoadCleanup();
        cleanup.registerScheduler(s);
        cleanup.register(scope::close);
        var report = cleanup.onLoadComplete();
        assertEquals(2, report.actionsRun());
        assertEquals(0, report.actionsFailed());
        assertEquals(0, s.trackedHandles());
        assertEquals(List.of("parse-tree"), released);
        assertTrue(scope.isClosed());
        assertEquals(0, scope.pendingReleases());
        // Second phase boundary: both releases are safe no-ops.
        assertEquals(0, cleanup.onLoadComplete().actionsFailed());
        assertEquals(List.of("parse-tree"), released);
    }
}
