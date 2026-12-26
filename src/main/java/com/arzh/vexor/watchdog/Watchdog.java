package com.arzh.vexor.watchdog;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Observe-only watchdog shell. No thread, cannot disable/kill/exit. Pure Java. */
public final class Watchdog {
    private final LongSupplier clockMillis;
    private final Map<String, Long> lastBeat = new LinkedHashMap<>();
    private final Map<String, Long> budgetMillis = new LinkedHashMap<>();

    public Watchdog(LongSupplier clockMillis) { this.clockMillis = clockMillis; }
    public void watch(String source, long budgetMs) {
        budgetMillis.put(source, budgetMs);
        lastBeat.put(source, clockMillis.getAsLong());
    }
    public void heartbeat(String source) { lastBeat.put(source, clockMillis.getAsLong()); }
    /** Sources over budget right now. Empty when nothing is watched. */
    public Map<String, Long> overdue() {
        long now = clockMillis.getAsLong();
        Map<String, Long> out = new LinkedHashMap<>();
        budgetMillis.forEach((source, budget) -> {
            long silent = now - lastBeat.getOrDefault(source, now);
            if (silent > budget) out.put(source, silent);
        });
        return out;
    }
}
