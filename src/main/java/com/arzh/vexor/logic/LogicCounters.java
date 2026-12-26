package com.arzh.vexor.logic;

/** Plain diagnostic counters for logic features. Single-threaded by design
 *  (server-thread features); snapshot is a value copy. */
public final class LogicCounters {
    private long allowed;
    private long skipped;
    private long errors;

    public void countAllowed() { allowed++; }
    public void countSkipped() { skipped++; }
    public void countError() { errors++; }

    public record Snapshot(long allowed, long skipped, long errors) {}

    public Snapshot snapshot() { return new Snapshot(allowed, skipped, errors); }
}
