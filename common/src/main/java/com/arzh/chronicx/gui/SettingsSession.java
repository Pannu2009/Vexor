package com.arzh.chronicx.gui;

import com.arzh.chronicx.config.ChangeImpact;
import com.arzh.chronicx.config.ChronicConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Draft-editing state behind the settings screen: edits accumulate in a
 * draft, nothing touches the live config until {@link #apply()}, and
 * {@link #cancel()} throws the draft away. Pure logic, no widgets.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Implements the apply/cancel behaviour in SPEC.md of this module.
 * Clean-room: original design from the spec.
 *
 * <p>Values are exchanged as {@link Boolean}, {@link Integer} or enum-name
 * {@link String} according to the descriptor kind, so the screen layer
 * needs no per-setting code.
 */
public final class SettingsSession {

    /** Result of {@link #apply()}: the new live config and what it forces. */
    public static final class Applied {
        private final ChronicConfig config;
        private final EnumSet<ChangeImpact.Effect> effects;
        private final List<String> changedIds;

        Applied(ChronicConfig config, EnumSet<ChangeImpact.Effect> effects,
                List<String> changedIds) {
            this.config = config;
            this.effects = effects;
            this.changedIds = Collections.unmodifiableList(
                    new ArrayList<String>(changedIds));
        }

        public ChronicConfig config() { return config; }
        public EnumSet<ChangeImpact.Effect> effects() {
            return EnumSet.copyOf(effects);
        }
        public List<String> changedIds() { return changedIds; }
        public boolean needsRemesh() {
            return effects.contains(ChangeImpact.Effect.REMESH_ALL);
        }
    }

    private ChronicConfig initial;
    private ChronicConfig.Builder draft;

    public SettingsSession(ChronicConfig initial) {
        this.initial = Objects.requireNonNull(initial, "initial");
        this.draft = initial.toBuilder();
    }

    public ChronicConfig initial() { return initial; }

    /** The draft as it would be applied right now. */
    public ChronicConfig draftConfig() { return draft.build(); }

    public Object getValue(String id) {
        return read(draftConfig(), id);
    }

    public Object getInitialValue(String id) {
        return read(initial, id);
    }

    private Object read(ChronicConfig c, String id) {
        if (SettingsCatalog.WORKER_THREADS.equals(id)) return c.workerThreads();
        if (SettingsCatalog.OCCLUSION_CULLING.equals(id)) return c.occlusionCulling();
        if (SettingsCatalog.TRANSLUCENT_SORTING.equals(id)) return c.translucentSorting().name();
        if (SettingsCatalog.UPLOAD_BUDGET_MS.equals(id)) return c.uploadBudgetMs();
        if (SettingsCatalog.CHUNK_UPDATE_SPEED.equals(id)) return c.chunkUpdateSpeed();
        if (SettingsCatalog.SMOOTH_LIGHTING.equals(id)) return c.smoothLightingMode().name();
        if (SettingsCatalog.LEAVES.equals(id)) return c.leavesMode().name();
        if (SettingsCatalog.DEBUG_OVERLAY.equals(id)) return c.debugOverlay();
        throw new IllegalArgumentException("unknown setting id: " + id);
    }

    /**
     * Sets one draft value, validated against its descriptor.
     *
     * @throws IllegalArgumentException on unknown id, wrong type,
     *         out-of-range integer, or unknown enum name. The draft is
     *         left unchanged in that case.
     */
    public void setValue(String id, Object value) {
        SettingDescriptor d = SettingsCatalog.byId(id);
        if (d == null) {
            throw new IllegalArgumentException("unknown setting id: " + id);
        }
        switch (d.kind()) {
            case BOOLEAN:
                if (!(value instanceof Boolean)) {
                    throw new IllegalArgumentException(id + " expects Boolean, got " + typeName(value));
                }
                setBool(id, (Boolean) value);
                break;
            case INT_RANGE:
                if (!(value instanceof Integer)) {
                    throw new IllegalArgumentException(id + " expects Integer, got " + typeName(value));
                }
                int v = (Integer) value;
                if (v < d.min() || v > d.max()) {
                    throw new IllegalArgumentException(id + "=" + v
                            + " out of range [" + d.min() + ", " + d.max() + "]");
                }
                setInt(id, v);
                break;
            case ENUM:
                if (!(value instanceof String) || !d.enumValues().contains(value)) {
                    throw new IllegalArgumentException(id + " expects one of "
                            + d.enumValues() + ", got " + value);
                }
                setEnum(id, (String) value);
                break;
            default:
                throw new IllegalStateException("unhandled kind " + d.kind());
        }
    }

    private String typeName(Object value) {
        return value == null ? "null" : value.getClass().getSimpleName();
    }

    private void setBool(String id, boolean v) {
        if (SettingsCatalog.OCCLUSION_CULLING.equals(id)) draft.occlusionCulling(v);
        else if (SettingsCatalog.DEBUG_OVERLAY.equals(id)) draft.debugOverlay(v);
        else throw new IllegalArgumentException("not a boolean setting: " + id);
    }

    private void setInt(String id, int v) {
        if (SettingsCatalog.WORKER_THREADS.equals(id)) draft.workerThreads(v);
        else if (SettingsCatalog.UPLOAD_BUDGET_MS.equals(id)) draft.uploadBudgetMs(v);
        else if (SettingsCatalog.CHUNK_UPDATE_SPEED.equals(id)) draft.chunkUpdateSpeed(v);
        else throw new IllegalArgumentException("not an integer setting: " + id);
    }

    private void setEnum(String id, String v) {
        if (SettingsCatalog.TRANSLUCENT_SORTING.equals(id)) {
            draft.translucentSorting(ChronicConfig.TranslucentSorting.valueOf(v));
        } else if (SettingsCatalog.SMOOTH_LIGHTING.equals(id)) {
            draft.smoothLightingMode(ChronicConfig.SmoothLightingMode.valueOf(v));
        } else if (SettingsCatalog.LEAVES.equals(id)) {
            draft.leavesMode(ChronicConfig.LeavesMode.valueOf(v));
        } else {
            throw new IllegalArgumentException("not an enum setting: " + id);
        }
    }

    /** Cycles an enum draft value to the next choice (button-click behaviour). */
    public String cycleEnum(String id) {
        SettingDescriptor d = SettingsCatalog.byId(id);
        if (d == null || d.kind() != SettingDescriptor.Kind.ENUM) {
            throw new IllegalArgumentException("not an enum setting: " + id);
        }
        String current = (String) getValue(id);
        int next = (d.enumValues().indexOf(current) + 1) % d.enumValues().size();
        String value = d.enumValues().get(next);
        setValue(id, value);
        return value;
    }

    public boolean isDirty() {
        return !draftConfig().equals(initial);
    }

    public List<String> changedIds() {
        List<String> out = new ArrayList<String>();
        ChronicConfig draftNow = draftConfig();
        for (SettingDescriptor d : SettingsCatalog.all()) {
            if (!Objects.equals(read(initial, d.id()), read(draftNow, d.id()))) {
                out.add(d.id());
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** True when the pending draft would force a full re-mesh on apply. */
    public boolean draftNeedsRemesh() {
        return ChangeImpact.between(initial, draftConfig())
                .contains(ChangeImpact.Effect.REMESH_ALL);
    }

    public void resetToDefaults() {
        draft = ChronicConfig.defaults().toBuilder();
    }

    public void cancel() {
        draft = initial.toBuilder();
    }

    /**
     * Commits the draft as the new initial config and reports the effects
     * the caller must perform (live apply, worker restart, re-sort,
     * re-mesh). Applying with no changes is a no-op with empty effects.
     */
    public Applied apply() {
        ChronicConfig next = draftConfig();
        Applied applied = new Applied(next,
                ChangeImpact.between(initial, next), changedIds());
        initial = next;
        draft = next.toBuilder();
        return applied;
    }
}
