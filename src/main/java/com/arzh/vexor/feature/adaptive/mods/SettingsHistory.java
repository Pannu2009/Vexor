/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;

/**
 * Bounded undo/redo history for applied presets.
 * Every apply snapshots the previous settings first, so a preset is always
 * one undo away from exactly where the player started.
 * Not thread-safe: call from the client/main thread only (see INTEGRATION.md).
 */
public final class SettingsHistory {

    public static final int DEFAULT_CAPACITY = 20;

    private final int capacity;
    private final Deque<VideoSettings> undoStack = new ArrayDeque<>();
    private final Deque<VideoSettings> redoStack = new ArrayDeque<>();
    private VideoSettings current;

    public SettingsHistory(VideoSettings initial) {
        this(initial, DEFAULT_CAPACITY);
    }

    public SettingsHistory(VideoSettings initial, int capacity) {
        this.current = Objects.requireNonNull(initial, "initial");
        this.capacity = Math.max(1, capacity);
    }

    public VideoSettings current() { return current; }
    public boolean canUndo() { return !undoStack.isEmpty(); }
    public boolean canRedo() { return !redoStack.isEmpty(); }
    public int undoDepth() { return undoStack.size(); }
    public int redoDepth() { return redoStack.size(); }

    /** Applies target settings, recording the previous ones for undo. No-op diffs record nothing. */
    public SettingsDiff apply(VideoSettings target) {
        Objects.requireNonNull(target, "target");
        SettingsDiff diff = SettingsDiff.between(current, target);
        if (diff.isEmpty()) return diff;
        pushBounded(undoStack, current);
        redoStack.clear();
        current = target;
        return diff;
    }

    /**
     * Applies a previewed recommendation. Rejects a stale preview: if the
     * current settings no longer match the diff the player confirmed
     * (options tweaked, another preset applied since), nothing is applied
     * and the caller must re-preview. History is left untouched on rejection.
     */
    public SettingsDiff apply(Recommendation recommendation) {
        Objects.requireNonNull(recommendation, "recommendation");
        if (!recommendation.diff().from().equals(current)) {
            throw new IllegalStateException(
                    "stale recommendation: settings changed since preview; re-preview before applying");
        }
        return apply(recommendation.settings());
    }

    public Optional<VideoSettings> undo() {
        if (undoStack.isEmpty()) return Optional.empty();
        pushBounded(redoStack, current);
        current = undoStack.pop();
        return Optional.of(current);
    }

    public Optional<VideoSettings> redo() {
        if (redoStack.isEmpty()) return Optional.empty();
        pushBounded(undoStack, current);
        current = redoStack.pop();
        return Optional.of(current);
    }

    private void pushBounded(Deque<VideoSettings> stack, VideoSettings value) {
        stack.push(value);
        while (stack.size() > capacity) stack.removeLast();
    }
}
