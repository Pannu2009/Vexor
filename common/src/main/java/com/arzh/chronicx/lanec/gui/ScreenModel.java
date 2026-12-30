package com.arzh.chronicx.lanec.gui;

import java.util.*;

/**
 * Pure state machine behind the ChronicX settings screen: tabs, search,
 * keyboard focus, scroll window, dirty tracking and the dirty-close prompt.
 * It emits Intents; the host performs them (persist, re-mesh, close). No
 * widget, font or Minecraft types here, so every transition is unit-testable.
 * Single-threaded by contract (screen thread).
 */
public final class ScreenModel {
    public enum Tab { ALL, PERFORMANCE, QUALITY, DEBUG }
    public enum State { EDITING, CONFIRM_CLOSE, CLOSED }
    public enum Intent { NONE, APPLY, APPLY_AND_CLOSE, DISCARD_AND_CLOSE, CLOSE, RESET_DRAFT }
    public enum CloseChoice { APPLY, DISCARD, KEEP_EDITING }

    private final List<SettingRow> rows;
    private final Set<String> changed = new HashSet<>();
    private final int viewportRows;
    private Tab tab = Tab.ALL;
    private String search = "";
    private List<SettingRow> filtered;
    private int focus = -1;      // index into filtered, -1 when empty
    private int scroll = 0;      // first visible index into filtered
    private State state = State.EDITING;

    public ScreenModel(List<SettingRow> rows, int viewportRows) {
        if (viewportRows < 1) throw new IllegalArgumentException("viewportRows<1");
        Set<String> ids = new HashSet<>();
        for (SettingRow r : rows)
            if (!ids.add(r.id())) throw new IllegalArgumentException("duplicate row " + r.id());
        this.rows = List.copyOf(rows);
        this.viewportRows = viewportRows;
        refilter();
    }

    // ---- filtering -------------------------------------------------------
    private void refilter() {
        String q = search.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        filtered = rows.stream()
                .filter(r -> tab == Tab.ALL || r.category().name().equals(tab.name()))
                .filter(r -> q.isEmpty() || r.id().contains(q)
                        || r.category().name().toLowerCase(Locale.ROOT).contains(q))
                .toList();
        focus = filtered.isEmpty() ? -1 : 0;
        scroll = 0;
    }
    public void setTab(Tab t) { requireEditing(); tab = Objects.requireNonNull(t); refilter(); }
    public void setSearch(String s) { requireEditing(); search = s == null ? "" : s; refilter(); }
    public Tab tab() { return tab; }
    public String search() { return search; }
    public List<SettingRow> filtered() { return filtered; }

    // ---- focus / scroll --------------------------------------------------
    public int focusIndex() { return focus; }
    public Optional<SettingRow> focused() {
        return focus < 0 ? Optional.empty() : Optional.of(filtered.get(focus));
    }
    public int scrollOffset() { return scroll; }
    public List<SettingRow> visibleWindow() {
        int end = Math.min(filtered.size(), scroll + viewportRows);
        return filtered.subList(scroll, end);
    }
    public void moveFocus(int delta) {
        requireEditing();
        if (filtered.isEmpty()) return;
        focus = Math.max(0, Math.min(filtered.size() - 1, focus + delta));
        reveal();
    }
    public void pageFocus(int pages) { moveFocus(pages * viewportRows); }
    public void focusFirst() { moveFocus(Integer.MIN_VALUE / 2); }
    public void focusLast() { moveFocus(Integer.MAX_VALUE / 2); }
    public void focusRow(String id) {
        requireEditing();
        for (int i = 0; i < filtered.size(); i++)
            if (filtered.get(i).id().equals(id)) { focus = i; reveal(); return; }
        throw new IllegalArgumentException("row not in current filter: " + id);
    }
    /** Mouse wheel / scrollbar: moves the window, focus follows into view. */
    public void scrollBy(int delta) {
        requireEditing();
        int max = Math.max(0, filtered.size() - viewportRows);
        scroll = Math.max(0, Math.min(max, scroll + delta));
        if (focus >= 0 && focus < scroll) focus = scroll;
        if (focus >= scroll + viewportRows) focus = scroll + viewportRows - 1;
    }
    private void reveal() {
        if (focus < scroll) scroll = focus;
        else if (focus >= scroll + viewportRows) scroll = focus - viewportRows + 1;
    }

    // ---- dirty / lifecycle ----------------------------------------------
    public void setChanged(String id, boolean isChanged) {
        requireEditing();
        if (rows.stream().noneMatch(r -> r.id().equals(id)))
            throw new IllegalArgumentException("unknown row " + id);
        if (isChanged) changed.add(id); else changed.remove(id);
    }
    public boolean isChanged(String id) { return changed.contains(id); }
    public int dirtyCount() { return changed.size(); }
    public boolean isDirty() { return !changed.isEmpty(); }
    public boolean applyEnabled() { return state == State.EDITING && isDirty(); }
    public boolean draftNeedsRemesh() {
        return rows.stream().anyMatch(r -> r.requiresRemesh() && changed.contains(r.id()));
    }
    public State state() { return state; }

    /** Apply stays on screen; host persists and then calls markClean(). */
    public Intent requestApply() {
        requireEditing();
        return isDirty() ? Intent.APPLY : Intent.NONE;
    }
    public void markClean() { changed.clear(); }

    public Intent requestReset() { requireEditing(); return Intent.RESET_DRAFT; }

    /** Esc / close button. Dirty drafts must be confirmed, never dropped. */
    public Intent requestClose() {
        requireEditing();
        if (!isDirty()) { state = State.CLOSED; return Intent.CLOSE; }
        state = State.CONFIRM_CLOSE;
        return Intent.NONE;
    }
    public Intent resolveClose(CloseChoice choice) {
        if (state != State.CONFIRM_CLOSE)
            throw new IllegalStateException("no close confirmation pending");
        return switch (choice) {
            case KEEP_EDITING -> { state = State.EDITING; yield Intent.NONE; }
            case DISCARD -> { changed.clear(); state = State.CLOSED; yield Intent.DISCARD_AND_CLOSE; }
            case APPLY -> { state = State.CLOSED; yield Intent.APPLY_AND_CLOSE; }
        };
    }
    private void requireEditing() {
        if (state != State.EDITING) throw new IllegalStateException("screen is " + state);
    }
}
