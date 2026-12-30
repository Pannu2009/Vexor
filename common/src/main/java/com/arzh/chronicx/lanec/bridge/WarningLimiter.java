package com.arzh.chronicx.lanec.bridge;

import java.util.*;

/**
 * Rate-limits bridge warnings by key: the first occurrence of each distinct
 * problem is reported, repeats are counted as suppressed. Geometry problems
 * are therefore never silent, but a broken mod cannot flood the log.
 */
public final class WarningLimiter {
    private final Map<String, Integer> seen = new HashMap<>();
    private final List<String> reported = new ArrayList<>();

    /** @return true if this occurrence should be logged now */
    public boolean warn(String key, String message) {
        int n = seen.merge(key, 1, Integer::sum);
        if (n == 1) { reported.add(message); return true; }
        return false;
    }
    public List<String> reported() { return List.copyOf(reported); }
    public int distinct() { return seen.size(); }
    public int suppressed() {
        int s = 0; for (int v : seen.values()) s += v - 1; return s;
    }
    public int occurrences(String key) { return seen.getOrDefault(key, 0); }
}
