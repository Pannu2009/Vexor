package com.arzh.vexor.profiler;

/** Profiler shell: bounded ring, no hooks wired in M0. Pure Java, allocation-free record. */
public final class Profiler {
    public enum Section { BOOT, TICK, RENDER, CHUNK_BUILD, OTHER }
    private static final int CAPACITY = 1024;
    private final long[] durations = new long[CAPACITY];
    private final int[] sections = new int[CAPACITY];
    private int head;
    private long total;

    public synchronized void record(Section section, long durationNanos) {
        durations[head] = durationNanos;
        sections[head] = section.ordinal();
        head = (head + 1) % CAPACITY;
        total++;
    }
    public synchronized long totalRecorded() { return total; }
    public synchronized long countFor(Section section) {
        long n = Math.min(total, CAPACITY), count = 0;
        for (int i = 0; i < n; i++) if (sections[i] == section.ordinal()) count++;
        return count;
    }
    public int capacity() { return CAPACITY; }
}
