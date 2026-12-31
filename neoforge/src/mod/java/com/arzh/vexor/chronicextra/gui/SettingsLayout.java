package com.arzh.vexor.chronicextra.gui;

/**
 * Pure layout math for {@link ChronicExtraScreen}: given the scaled GUI
 * size, where the panel, category sidebar, row list and footer sit.
 * No Minecraft types, so breakpoints can be sanity-checked headless.
 *
 * Responsive rules (all units are scaled GUI pixels):
 * <ul>
 *   <li>Panel caps at 620x440 and keeps a 6px margin to the screen edge.</li>
 *   <li>Sidebar: 128 wide on wide panels, 104 mid, 88 narrow; below a
 *       330px panel it collapses to a category strip under the header.</li>
 *   <li>Row control box shrinks in steps as the list narrows; the label
 *       column always keeps at least ~90px and truncates with an ellipsis
 *       instead of overlapping the control.</li>
 * </ul>
 * Reference sizes: 1366x768 at GUI scale 2 is 683x384, at scale 3 is
 * 455x256; 854x480 at scale 2 is 427x240. All land in sidebar mode.
 */
final class SettingsLayout {
    static final int HEADER_H = 34;
    static final int FOOTER_H = 34;
    static final int STRIP_H = 26;
    static final int CONTENT_PAD = 10;
    static final int SEARCH_ROW_H = 28;
    static final int ROW_H = 24;
    static final int SECTION_HEADER_H = 18;
    static final int RESET_ZONE_W = 18;
    static final int SCROLLBAR_W = 8;

    final int panelX, panelY, panelW, panelH;
    final boolean stripMode;
    final int sidebarW;
    final int contentX, contentY, contentW, contentH;
    final int listX, listY, listW, listH;
    final int rowW, controlW, nameW;

    private SettingsLayout(int width, int height) {
        panelW = Math.min(width - 12, 620);
        panelH = Math.min(height - 12, 440);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;

        stripMode = panelW < 330;
        sidebarW = stripMode ? 0
                : panelW >= 520 ? 128
                : panelW >= 400 ? 104
                : 88;

        contentX = panelX + sidebarW;
        contentY = panelY + HEADER_H + (stripMode ? STRIP_H : 0);
        contentW = panelW - sidebarW;
        contentH = panelH - HEADER_H - FOOTER_H - (stripMode ? STRIP_H : 0);

        listX = contentX + CONTENT_PAD;
        listY = contentY + SEARCH_ROW_H + 4;
        listW = contentW - CONTENT_PAD * 2;
        listH = Math.max(ROW_H, contentH - SEARCH_ROW_H - 8);

        rowW = listW - SCROLLBAR_W;
        controlW = rowW >= 340 ? 140
                : rowW >= 270 ? 120
                : rowW >= 210 ? 104
                : 88;
        // Label column: row minus control, reset zone, gaps and left pad.
        nameW = Math.max(48, rowW - controlW - RESET_ZONE_W - 20);
    }

    static SettingsLayout compute(int width, int height) {
        return new SettingsLayout(width, height);
    }

    int footerY() { return panelY + panelH - FOOTER_H; }

    /** X of the control box inside a row starting at {@link #listX}. */
    int controlX() { return listX + rowW - RESET_ZONE_W - controlW; }

    /** X of the per-row reset button (rightmost zone of the row). */
    int resetX() { return listX + rowW - RESET_ZONE_W + 1; }

    /** Width available for the section title next to search/reset. */
    int searchW(boolean searching) {
        int w = Math.min(180, listW * 45 / 100);
        if (searching) w += 62; // reset-section button hides while searching
        return Math.max(84, Math.min(w, listW - 70));
    }
}
