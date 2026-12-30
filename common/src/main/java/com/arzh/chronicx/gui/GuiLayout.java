package com.arzh.chronicx.gui;

/**
 * Pure layout math for the settings screen's scrolling list: how many rows
 * fit, where the scrollbar thumb sits, how far scrolling may go.
 * Integer pixel arithmetic only; the screen layer draws with these numbers.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: elementary layout arithmetic, original to this module.
 */
public final class GuiLayout {

    /** Smallest scrollbar thumb height in pixels, so it stays grabbable. */
    public static final int MIN_THUMB_PX = 12;

    private GuiLayout() { }

    private static void requirePositive(String name, int v) {
        if (v <= 0) {
            throw new IllegalArgumentException(name + " must be > 0, got " + v);
        }
    }

    /** Total content height for {@code rows} rows with {@code spacing} between them. */
    public static int contentHeight(int rows, int rowHeight, int spacing) {
        requirePositive("rowHeight", rowHeight);
        if (rows < 0 || spacing < 0) {
            throw new IllegalArgumentException("rows/spacing must be >= 0");
        }
        if (rows == 0) return 0;
        return rows * rowHeight + (rows - 1) * spacing;
    }

    /** Whole rows fully visible in a viewport of the given height. */
    public static int visibleRowCount(int viewportHeight, int rowHeight, int spacing) {
        requirePositive("viewportHeight", viewportHeight);
        requirePositive("rowHeight", rowHeight);
        if (spacing < 0) {
            throw new IllegalArgumentException("spacing must be >= 0");
        }
        int count = 0;
        while (contentHeight(count + 1, rowHeight, spacing) <= viewportHeight) {
            count++;
        }
        return count;
    }

    /** Largest legal scroll offset; 0 when everything already fits. */
    public static int maxScroll(int contentHeight, int viewportHeight) {
        requirePositive("viewportHeight", viewportHeight);
        return Math.max(0, contentHeight - viewportHeight);
    }

    public static int clampScroll(int offset, int contentHeight, int viewportHeight) {
        return Math.max(0, Math.min(offset, maxScroll(contentHeight, viewportHeight)));
    }

    /** Y position of a row's top edge relative to the viewport top. */
    public static int rowTop(int index, int rowHeight, int spacing, int scrollOffset) {
        if (index < 0) {
            throw new IllegalArgumentException("index must be >= 0");
        }
        requirePositive("rowHeight", rowHeight);
        return index * (rowHeight + spacing) - scrollOffset;
    }

    /** Scrollbar thumb height; full track height when content fits. */
    public static int thumbHeight(int trackHeight, int contentHeight, int viewportHeight) {
        requirePositive("trackHeight", trackHeight);
        requirePositive("viewportHeight", viewportHeight);
        if (contentHeight <= viewportHeight) {
            return trackHeight;
        }
        int proportional = (int) ((long) trackHeight * viewportHeight / contentHeight);
        return Math.max(MIN_THUMB_PX, Math.min(trackHeight, proportional));
    }

    /** Scrollbar thumb top offset within its track for a scroll position. */
    public static int thumbTop(int trackHeight, int contentHeight,
                               int viewportHeight, int scrollOffset) {
        int thumb = thumbHeight(trackHeight, contentHeight, viewportHeight);
        int max = maxScroll(contentHeight, viewportHeight);
        if (max == 0) {
            return 0;
        }
        int clamped = clampScroll(scrollOffset, contentHeight, viewportHeight);
        return (int) ((long) (trackHeight - thumb) * clamped / max);
    }

    /** Scroll offset that makes a row visible with the least movement. */
    public static int scrollToReveal(int index, int rowHeight, int spacing,
                                     int viewportHeight, int currentOffset) {
        int top = rowTop(index, rowHeight, spacing, 0);
        int bottom = top + rowHeight;
        if (top < currentOffset) {
            return top;
        }
        if (bottom > currentOffset + viewportHeight) {
            return bottom - viewportHeight;
        }
        return currentOffset;
    }
}
