package com.arzh.vexor.chronicload;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * One load phase's temporary-allocation release list.
 *
 * <p>Register cleanup for parse trees, scratch buffers and other phase-only
 * data; {@link #close()} runs releases in reverse registration order and is
 * idempotent. A failing release never blocks the rest — the first failure
 * is rethrown after all releases ran, with later ones suppressed onto it.
 */
public final class PhaseScope implements AutoCloseable {
    private final String name;
    // Non-final: close() swaps in a fresh deque so the grown backing
    // array (sized to the phase's peak release count) is dropped too,
    // not just emptied, if the scope object itself is retained.
    private Deque<Runnable> releases = new ArrayDeque<>();
    private boolean closed;

    public PhaseScope(String name) { this.name = Objects.requireNonNull(name, "name"); }

    public String name() { return name; }
    public boolean isClosed() { return closed; }
    public int pendingReleases() { return releases.size(); }

    /** Register a release; if the scope is already closed, run it now. */
    public void onRelease(Runnable release) {
        Objects.requireNonNull(release, "release");
        if (closed) {
            release.run();
            return;
        }
        releases.addLast(release);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        RuntimeException first = null;
        while (!releases.isEmpty()) {
            try {
                releases.pollLast().run();
            } catch (RuntimeException e) {
                if (first == null) first = e; else first.addSuppressed(e);
            }
        }
        releases = new ArrayDeque<>();
        if (first != null) throw first;
    }
}
