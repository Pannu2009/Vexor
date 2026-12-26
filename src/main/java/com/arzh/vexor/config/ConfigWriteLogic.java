package com.arzh.vexor.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure per-field config-write scheduling. A slider drag marks only its own
 * field dirty, repeatedly; the field becomes due for one TOML write once it
 * has been quiet for the debounce delay. Unrelated fields are never written
 * because one field changed (the old wholesale persist did exactly that,
 * and could overwrite a config reload that landed while the screen was
 * open). No Minecraft/NeoForge types and no clock: callers pass millis.
 */
public final class ConfigWriteLogic {
    public static final long DEFAULT_DEBOUNCE_MS = 400L;

    /** Tracks dirty fields and when each was last touched. */
    public static final class Debouncer {
        private final Map<String, Long> dirtySinceMs = new LinkedHashMap<>();

        /** Mark one field dirty (or refresh its quiet timer). */
        public void mark(String fieldId, long nowMs) {
            if (fieldId == null || fieldId.isBlank()) return;
            dirtySinceMs.put(fieldId, nowMs);
        }

        public boolean isDirty(String fieldId) {
            return dirtySinceMs.containsKey(fieldId);
        }

        public int dirtyCount() {
            return dirtySinceMs.size();
        }

        /**
         * Fields quiet for at least {@code delayMs}, in mark order. Due
         * fields are removed from the dirty set: the caller writes exactly
         * these fields, one write each.
         */
        public List<String> drainDue(long nowMs, long delayMs) {
            List<String> due = new ArrayList<>();
            var it = dirtySinceMs.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Long> e = it.next();
                if (nowMs - e.getValue() >= Math.max(0L, delayMs)) {
                    due.add(e.getKey());
                    it.remove();
                }
            }
            return due;
        }

        /**
         * Fields quiet for at least {@code delayMs}, in mark order, WITHOUT
         * removing them. The caller writes each field and calls
         * {@link #remove(String)} only on success; on failure it calls
         * {@link #markFailed(String, long)} so the field stays dirty and is
         * retried after another quiet delay instead of being lost.
         */
        public List<String> dueFields(long nowMs, long delayMs) {
            List<String> due = new ArrayList<>();
            for (Map.Entry<String, Long> e : dirtySinceMs.entrySet()) {
                if (nowMs - e.getValue() >= Math.max(0L, delayMs)) due.add(e.getKey());
            }
            return due;
        }

        /** Drop one field after its write succeeded. */
        public void remove(String fieldId) {
            if (fieldId != null) dirtySinceMs.remove(fieldId);
        }

        /**
         * A write failed: keep the field dirty and restart its quiet timer
         * so the next {@link #dueFields} retry happens after the debounce
         * delay, not on the very next tick.
         */
        public void markFailed(String fieldId, long nowMs) {
            if (fieldId == null || fieldId.isBlank()) return;
            dirtySinceMs.put(fieldId, nowMs);
        }

        /** Every dirty field (screen close / tab switch), clearing the set. */
        public List<String> drainAll() {
            List<String> all = new ArrayList<>(dirtySinceMs.keySet());
            dirtySinceMs.clear();
            return all;
        }
    }

    private ConfigWriteLogic() {}
}
