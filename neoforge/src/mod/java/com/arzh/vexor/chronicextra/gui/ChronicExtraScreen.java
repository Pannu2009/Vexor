package com.arzh.vexor.chronicextra.gui;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Kind;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Row;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Section;
import com.arzh.vexor.chronicextra.DiagnosticsSnapshot;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;

/**
 * Vexor settings screen (ChronicExtra): category sidebar on the left,
 * compact label-left / control-right rows in a smooth-scrolling list,
 * search across all categories, per-row and per-category reset.
 *
 * Own code and own layout; only the behaviour (categories, compact rows,
 * scrolling, search) follows the familiar video-settings pattern.
 * {@link ChronicExtraScreenModel} still owns row contents and click
 * semantics, {@link ChronicExtraOptions} owns persistence and defaults;
 * this screen renders, scrolls, and forwards activations unchanged.
 * Vanilla-option rows and diagnostics refresh are handled here exactly
 * as before.
 */
public final class ChronicExtraScreen extends Screen {
    // Palette: deep charcoal panel, ember accent. Solid ARGB.
    private static final int DIM = 0xB00B0D10;
    private static final int PANEL = 0xF21B1E23;
    private static final int PANEL_EDGE = 0xFF363C44;
    private static final int SIDEBAR = 0xF215171B;
    private static final int SEPARATOR = 0xFF2A2F36;
    private static final int ROW_HOVER = 0xFF23282F;
    private static final int ROW_SELECTED = 0xFF262C34;
    private static final int CONTROL = 0xFF2B313A;
    private static final int CONTROL_HOVER = 0xFF353D48;
    private static final int CONTROL_EDGE = 0xFF454E5A;
    private static final int ACCENT = 0xFFE8641C;
    private static final int ACCENT_DIM = 0xFF8A3D12;
    private static final int TEXT = 0xFFF0F2F4;
    private static final int MUTED = 0xFF9AA3AD;
    private static final int FAINT = 0xFF6B7480;
    private static final int AMBER = 0xFFFFB020;
    private static final int OFF_TRACK = 0xFF3A414B;

    private final Screen parent;
    private final ChronicExtraOptions opt = ChronicExtraOptions.get();
    private Section section = Section.PERFORMANCE;
    private DiagnosticsSnapshot diagnostics;

    private SettingsLayout layout;
    private EditBox searchBox;
    private String query = "";

    /** One entry in the scrolling list: a setting row, a section header
     *  (search results), or a wrapped block of plain text (info lines,
     *  diagnostics output). */
    private sealed interface Item {
        int height();
    }
    private record RowItem(Row row, String name, String value, boolean modified)
            implements Item {
        @Override public int height() { return SettingsLayout.ROW_H; }
        boolean actionable() { return row.kind() != Kind.INFO; }
    }
    private record HeaderItem(String text) implements Item {
        @Override public int height() { return SettingsLayout.SECTION_HEADER_H; }
    }
    private record TextItem(List<String> lines) implements Item {
        @Override public int height() { return lines.size() * 11 + 8; }
    }

    private List<Item> items = List.of();
    private int[] itemOffsets = new int[0];
    private int contentHeight;
    private double scroll;
    private double scrollTarget;
    private int focusIndex = -1;      // index into items, keyboard focus
    private boolean focusVisible;
    private boolean draggingScrollbar;
    private boolean restartPending;

    public ChronicExtraScreen(Screen parent) {
        super(Component.literal("Vexor Settings"));
        this.parent = parent;
    }

    public static Screen create(Screen parent) { return new ChronicExtraScreen(parent); }

    // ---------------------------------------------------------------- init

    @Override protected void init() {
        layout = SettingsLayout.compute(width, height);
        if (section == Section.DIAGNOSTICS && diagnostics == null) {
            diagnostics = DiagnosticsSnapshot.collect(opt);
        }
        searchBox = new EditBox(font, 0, 0, 100, 18,
                Component.literal("Search settings"));
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.literal("Search settings"));
        searchBox.setValue(query);
        searchBox.setResponder(value -> {
            query = value;
            layoutSearchBox();
            refreshItems(true);
        });
        addRenderableWidget(searchBox);
        layoutSearchBox();
        refreshItems(false);
    }

    private boolean searching() { return !query.isBlank(); }

    private void layoutSearchBox() {
        int w = layout.searchW(searching());
        searchBox.setX(layout.listX + layout.listW - w);
        searchBox.setY(layout.contentY + 5);
        searchBox.setWidth(w);
        searchBox.setHeight(18);
    }

    /** Rebuild the visible item list from the model. Scroll is kept
     *  (clamped) unless {@code resetScroll} — e.g. after typing. */
    private void refreshItems(boolean resetScroll) {
        List<Item> out = new ArrayList<>();
        if (searching()) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            for (Section s : Section.values()) {
                List<Item> matches = new ArrayList<>();
                for (Row row : ChronicExtraScreenModel.rows(s, opt)) {
                    if (row.label().toLowerCase(Locale.ROOT).contains(q)
                            || s.title.toLowerCase(Locale.ROOT).contains(q)) {
                        matches.add(toItem(row));
                    }
                }
                if (!matches.isEmpty()) {
                    out.add(new HeaderItem(s.title));
                    out.addAll(matches);
                }
            }
            if (out.isEmpty()) {
                out.add(new TextItem(List.of("No settings match \"" + query.trim() + "\"")));
            }
        } else {
            for (Row row : ChronicExtraScreenModel.rows(section, opt)) {
                out.add(toItem(row));
            }
            if (section == Section.DIAGNOSTICS && diagnostics != null) {
                out.add(new HeaderItem("Snapshot"));
                for (String line : diagnostics.lines(opt.diagnostics.verbose)) {
                    out.add(new TextItem(wrap(line, layout.rowW - 16)));
                }
            }
        }
        items = out;
        itemOffsets = new int[items.size()];
        int y = 0;
        for (int i = 0; i < items.size(); i++) {
            itemOffsets[i] = y;
            y += items.get(i).height();
        }
        contentHeight = y;
        if (resetScroll) {
            scroll = scrollTarget = 0;
            focusIndex = -1;
        }
        scrollTarget = clampScroll(scrollTarget);
        scroll = clampScroll(scroll);
        if (focusIndex >= items.size()) focusIndex = -1;
    }

    /** Split the model's "Name: value" label into the two row columns.
     *  Vanilla rows get their live vanilla value as the control text. */
    private Item toItem(Row row) {
        String label = row.label();
        String name = label;
        String value = null;
        int split = label.indexOf(": ");
        if (split > 0) {
            name = label.substring(0, split);
            value = label.substring(split + 2);
        }
        switch (row.id()) {
            case "vanilla_render_distance" ->
                    value = minecraft.options.renderDistance().get() + " chunks";
            case "vanilla_particles" -> value = switch (minecraft.options.particles().get()) {
                case ALL -> "All";
                case DECREASED -> "Decreased";
                case MINIMAL -> "Minimal";
            };
            case "vanilla_clouds" -> value = switch (minecraft.options.cloudStatus().get()) {
                case OFF -> "Off";
                case FAST -> "Fast";
                case FANCY -> "Fancy";
            };
            case "diagnostics_refresh" -> value = "Refresh";
            default -> { }
        }
        if (row.kind() == Kind.INFO && value == null) {
            return new TextItem(wrap(label, layout.rowW - 16));
        }
        return new RowItem(row, name, value, RowDefaults.isModified(row.id(), opt));
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (font.width(rest) > maxWidth && !rest.isEmpty()) {
            String head = font.plainSubstrByWidth(rest, maxWidth);
            int space = head.lastIndexOf(' ');
            if (space > maxWidth / 12) head = head.substring(0, space);
            if (head.isEmpty()) break;
            lines.add(head);
            rest = rest.substring(head.length()).stripLeading();
        }
        lines.add(rest);
        return lines;
    }

    private double maxScroll() {
        return Math.max(0, contentHeight - layout.listH);
    }

    private double clampScroll(double v) {
        return Math.max(0, Math.min(maxScroll(), v));
    }

    // -------------------------------------------------------------- render

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        // Ease toward the scroll target for smooth wheel/drag motion.
        scroll += (scrollTarget - scroll) * 0.35;
        if (Math.abs(scrollTarget - scroll) < 0.5) scroll = scrollTarget;

        g.fill(0, 0, width, height, DIM);
        drawPanel(g);
        drawHeader(g, mx, my);
        drawCategories(g, mx, my);
        drawContentHeader(g, mx, my);
        drawList(g, mx, my);
        drawFooter(g, mx, my);
        if (searchBox != null) searchBox.render(g, mx, my, partial);
        drawTooltip(g, mx, my);
    }

    private void drawPanel(GuiGraphics g) {
        int x = layout.panelX, y = layout.panelY;
        int x2 = x + layout.panelW, y2 = y + layout.panelH;
        g.fill(x - 1, y - 1, x2 + 1, y2 + 1, PANEL_EDGE);
        g.fill(x, y, x2, y2, PANEL);
        if (!layout.stripMode) {
            g.fill(x, y + SettingsLayout.HEADER_H, x + layout.sidebarW,
                    layout.footerY(), SIDEBAR);
            g.fill(x + layout.sidebarW, y + SettingsLayout.HEADER_H,
                    x + layout.sidebarW + 1, layout.footerY(), SEPARATOR);
        }
        g.fill(x, y + SettingsLayout.HEADER_H - 1, x2,
                y + SettingsLayout.HEADER_H, SEPARATOR);
        g.fill(x, layout.footerY(), x2, layout.footerY() + 1, SEPARATOR);
    }

    private void drawHeader(GuiGraphics g, int mx, int my) {
        int x = layout.panelX + 12;
        int cy = layout.panelY + SettingsLayout.HEADER_H / 2;
        // Small ember mark + title.
        g.fill(x, cy - 5, x + 10, cy + 5, ACCENT);
        g.fill(x + 3, cy - 2, x + 7, cy + 2, PANEL);
        g.drawString(font, "Vexor Settings", x + 16, cy - 4, TEXT);

        int right = layout.panelX + layout.panelW - 12;
        if (opt.safeMode()) {
            String badge = "SAFE MODE";
            int bw = font.width(badge) + 10;
            g.fill(right - bw, cy - 7, right, cy + 7, 0xFF3A2A08);
            g.drawString(font, badge, right - bw + 5, cy - 4, AMBER);
            right -= bw + 8;
        }
        if (restartPending) {
            String note = "Restart to apply changes";
            int avail = right - (x + 16 + font.width("Vexor Settings") + 12);
            String shown = truncate(note, Math.max(0, avail));
            if (!shown.isEmpty()) {
                g.drawString(font, shown, right - font.width(shown), cy - 4, AMBER);
            }
        }
    }

    /** Category cell rects, sidebar or collapsed strip. Index = ordinal. */
    private int[] categoryRect(int index) {
        if (layout.stripMode) {
            int cellW = layout.panelW / Section.values().length;
            return new int[]{layout.panelX + index * cellW,
                    layout.panelY + SettingsLayout.HEADER_H,
                    index == Section.values().length - 1
                            ? layout.panelW - index * cellW : cellW,
                    SettingsLayout.STRIP_H};
        }
        return new int[]{layout.panelX + 6,
                layout.contentY + 6 + index * 28,
                layout.sidebarW - 12, 26};
    }

    private void drawCategories(GuiGraphics g, int mx, int my) {
        for (Section s : Section.values()) {
            int[] r = categoryRect(s.ordinal());
            boolean selected = !searching() && s == section;
            boolean hover = inside(mx, my, r);
            if (selected) g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], ROW_SELECTED);
            else if (hover) g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], ROW_HOVER);
            if (selected) {
                if (layout.stripMode) {
                    g.fill(r[0], r[1] + r[3] - 2, r[0] + r[2], r[1] + r[3], ACCENT);
                } else {
                    g.fill(r[0], r[1], r[0] + 3, r[1] + r[3], ACCENT);
                }
            }
            String label = truncate(s.title, r[2] - 16);
            int tx = layout.stripMode
                    ? r[0] + (r[2] - font.width(label)) / 2
                    : r[0] + 10;
            g.drawString(font, label, tx, r[1] + (r[3] - 8) / 2,
                    selected ? TEXT : MUTED);
        }
        if (layout.stripMode) {
            int y = layout.panelY + SettingsLayout.HEADER_H + SettingsLayout.STRIP_H - 1;
            g.fill(layout.panelX, y, layout.panelX + layout.panelW, y + 1, SEPARATOR);
        }
    }

    private int[] resetSectionRect() {
        int w = 58;
        int searchW = layout.searchW(searching());
        return new int[]{layout.listX + layout.listW - searchW - w - 6,
                layout.contentY + 5, w, 18};
    }

    private void drawContentHeader(GuiGraphics g, int mx, int my) {
        int titleY = layout.contentY + 10;
        String title = searching() ? "Search" : section.title;
        int titleMax = layout.listW - layout.searchW(searching())
                - (searching() ? 8 : 72);
        g.drawString(font, truncate(title, Math.max(24, titleMax)),
                layout.listX + 2, titleY, TEXT);
        if (!searching()) {
            int[] r = resetSectionRect();
            boolean enabled = RowDefaults.sectionModified(section, opt);
            drawSmallButton(g, r, "Reset", mx, my, enabled);
        }
    }

    private void drawList(GuiGraphics g, int mx, int my) {
        int listX = layout.listX, listY = layout.listY;
        g.enableScissor(listX, listY, listX + layout.listW, listY + layout.listH);
        for (int i = 0; i < items.size(); i++) {
            int y = listY + itemOffsets[i] - (int) Math.round(scroll);
            Item item = items.get(i);
            if (y + item.height() < listY || y > listY + layout.listH) continue;
            if (item instanceof HeaderItem header) {
                g.drawString(font, header.text().toUpperCase(Locale.ROOT),
                        listX + 2, y + 6, FAINT);
            } else if (item instanceof TextItem text) {
                int ty = y + 4;
                for (String line : text.lines()) {
                    g.drawString(font, line, listX + 8, ty, MUTED);
                    ty += 11;
                }
            } else if (item instanceof RowItem rowItem) {
                drawRow(g, rowItem, i, y, mx, my);
            }
        }
        g.disableScissor();
        drawScrollbar(g, mx, my);
    }

    private void drawRow(GuiGraphics g, RowItem item, int index, int y, int mx, int my) {
        Row row = item.row();
        int x = layout.listX;
        boolean hover = item.actionable()
                && mx >= x && mx < x + layout.rowW
                && my >= y && my < y + SettingsLayout.ROW_H
                && my >= layout.listY && my < layout.listY + layout.listH;
        if (hover) {
            g.fill(x, y + 1, x + layout.rowW, y + SettingsLayout.ROW_H - 1, ROW_HOVER);
        }
        if (focusVisible && index == focusIndex) {
            outline(g, x, y + 1, layout.rowW, SettingsLayout.ROW_H - 2, ACCENT_DIM);
        }
        int textY = y + (SettingsLayout.ROW_H - 8) / 2;
        if (item.modified()) {
            g.fill(x + 3, y + SettingsLayout.ROW_H / 2 - 2,
                    x + 7, y + SettingsLayout.ROW_H / 2 + 2, ACCENT);
        }
        String name = truncate(item.name(), layout.nameW
                - (row.requiresRestart() ? 10 : 0));
        g.drawString(font, name, x + 10, textY,
                row.kind() == Kind.INFO ? MUTED : TEXT);
        if (row.requiresRestart()) {
            g.drawString(font, "*", x + 10 + font.width(name) + 2, textY, AMBER);
        }

        int cx = layout.controlX();
        int cy = y + 3;
        int ch = SettingsLayout.ROW_H - 6;
        switch (row.kind()) {
            case TOGGLE -> drawToggle(g, cx, cy, layout.controlW, ch,
                    "ON".equals(item.value()), hover);
            case CYCLE, SCREEN -> drawValueBox(g, cx, cy, layout.controlW, ch,
                    item.value() == null ? "" : item.value(), hover);
            case INFO -> {
                if (item.value() != null) {
                    // Value may borrow unused label space, never overlap it.
                    int valueMax = layout.rowW - SettingsLayout.RESET_ZONE_W
                            - 18 - font.width(name);
                    String v = truncate(item.value(), Math.max(24, valueMax));
                    g.drawString(font, v, cx + layout.controlW - font.width(v),
                            textY, MUTED);
                }
            }
        }

        if (item.modified() && RowDefaults.resettable(row.id())) {
            int rx = layout.resetX();
            boolean resetHover = mx >= rx && mx < rx + SettingsLayout.RESET_ZONE_W
                    && my >= y && my < y + SettingsLayout.ROW_H;
            g.drawString(font, "↺", rx + 4, textY, resetHover ? TEXT : FAINT);
        }
    }

    private void drawToggle(GuiGraphics g, int x, int y, int w, int h,
                            boolean on, boolean hover) {
        // Value text left, switch pill right-aligned in the control zone.
        String label = on ? "ON" : "OFF";
        int pillW = 30;
        int pillX = x + w - pillW;
        g.drawString(font, label, pillX - font.width(label) - 6,
                y + (h - 8) / 2, on ? TEXT : MUTED);
        g.fill(pillX, y + 2, pillX + pillW, y + h - 2, on ? ACCENT : OFF_TRACK);
        int knob = h - 8;
        int knobX = on ? pillX + pillW - knob - 3 : pillX + 3;
        g.fill(knobX, y + 4, knobX + knob, y + 4 + knob, 0xFFFFFFFF);
        if (hover) outline(g, pillX - 1, y + 1, pillW + 2, h - 2, CONTROL_EDGE);
    }

    private void drawValueBox(GuiGraphics g, int x, int y, int w, int h,
                              String value, boolean hover) {
        g.fill(x, y, x + w, y + h, hover ? CONTROL_HOVER : CONTROL);
        outline(g, x, y, w, h, CONTROL_EDGE);
        String shown = truncate(value, w - 22);
        g.drawString(font, shown, x + (w - font.width(shown)) / 2 - 4,
                y + (h - 8) / 2, TEXT);
        g.drawString(font, "›", x + w - 11, y + (h - 8) / 2, MUTED);
    }

    private void drawSmallButton(GuiGraphics g, int[] r, String label,
                                 int mx, int my, boolean enabled) {
        boolean hover = enabled && inside(mx, my, r);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3],
                hover ? CONTROL_HOVER : CONTROL);
        outline(g, r[0], r[1], r[2], r[3], CONTROL_EDGE);
        String shown = truncate(label, r[2] - 10);
        g.drawString(font, shown, r[0] + (r[2] - font.width(shown)) / 2,
                r[1] + (r[3] - 8) / 2, enabled ? TEXT : FAINT);
    }

    private int[] thumbRect() {
        if (maxScroll() <= 0) return null;
        int trackX = layout.listX + layout.listW - 5;
        int trackH = layout.listH;
        int thumbH = Math.max(18, trackH * layout.listH / Math.max(1, contentHeight));
        int thumbY = layout.listY
                + (int) ((trackH - thumbH) * (scroll / maxScroll()));
        return new int[]{trackX, thumbY, 4, thumbH};
    }

    private void drawScrollbar(GuiGraphics g, int mx, int my) {
        int[] thumb = thumbRect();
        if (thumb == null) return;
        int trackX = layout.listX + layout.listW - 5;
        g.fill(trackX, layout.listY, trackX + 4, layout.listY + layout.listH, SEPARATOR);
        boolean hover = draggingScrollbar || inside(mx, my, thumb);
        g.fill(thumb[0], thumb[1], thumb[0] + thumb[2], thumb[1] + thumb[3],
                hover ? MUTED : FAINT);
    }

    private int[] vanillaRect() {
        int w = layout.panelW >= 460 ? 168 : layout.panelW >= 360 ? 140 : 112;
        int doneW = 92;
        return new int[]{layout.panelX + layout.panelW - 12 - doneW - 8 - w,
                layout.footerY() + 7, w, 20};
    }

    private int[] doneRect() {
        return new int[]{layout.panelX + layout.panelW - 12 - 92,
                layout.footerY() + 7, 92, 20};
    }

    private void drawFooter(GuiGraphics g, int mx, int my) {
        int[] vanilla = vanillaRect();
        int legendX = layout.panelX + 12;
        int legendMax = vanilla[0] - legendX - 10;
        if (legendMax >= 90) {
            String legend = "* applies after restart";
            g.drawString(font, truncate(legend, legendMax), legendX,
                    layout.footerY() + 13, FAINT);
        }
        drawSmallButton(g, vanilla, "Vanilla video settings", mx, my, true);
        int[] done = doneRect();
        boolean hover = inside(mx, my, done);
        g.fill(done[0], done[1], done[0] + done[2], done[1] + done[3],
                hover ? 0xFFF07830 : ACCENT);
        String label = "Done";
        g.drawString(font, label, done[0] + (done[2] - font.width(label)) / 2,
                done[1] + 6, 0xFFFFFFFF);
    }

    private void drawTooltip(GuiGraphics g, int mx, int my) {
        List<Component> lines = new ArrayList<>();
        for (Section s : Section.values()) {
            if (inside(mx, my, categoryRect(s.ordinal()))
                    && font.width(s.title) > categoryRect(s.ordinal())[2] - 16) {
                lines.add(Component.literal(s.title));
            }
        }
        int index = itemAt(mx, my);
        if (index >= 0 && items.get(index) instanceof RowItem item) {
            Row row = item.row();
            boolean overReset = item.modified() && RowDefaults.resettable(row.id())
                    && mx >= layout.resetX();
            if (overReset) {
                lines.add(Component.literal("Reset to default"));
            } else {
                boolean valueCut = item.value() != null
                        && row.kind() != Kind.TOGGLE
                        && font.width(item.value()) > layout.controlW - 22;
                if (font.width(item.name()) > layout.nameW || valueCut) {
                    lines.add(Component.literal(item.name()
                            + (item.value() != null ? ": " + item.value() : "")));
                }
                if (row.requiresRestart()) {
                    lines.add(Component.literal("* Applies after restart"));
                }
                if (item.modified()) {
                    lines.add(Component.literal("Changed from default"));
                }
            }
        }
        if (!lines.isEmpty()) g.renderComponentTooltip(font, lines, mx, my);
    }

    // --------------------------------------------------------------- input

    /** Item index under the mouse inside the list viewport, or -1. */
    private int itemAt(double mx, double my) {
        if (mx < layout.listX || mx >= layout.listX + layout.listW
                || my < layout.listY || my >= layout.listY + layout.listH) {
            return -1;
        }
        double contentY = my - layout.listY + scroll;
        for (int i = 0; i < items.size(); i++) {
            if (contentY >= itemOffsets[i]
                    && contentY < itemOffsets[i] + items.get(i).height()) {
                return i;
            }
        }
        return -1;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        focusVisible = false;
        if (button == 0) {
            int[] thumb = thumbRect();
            if (thumb != null && mx >= thumb[0] - 3 && mx < thumb[0] + thumb[2] + 3
                    && my >= layout.listY && my < layout.listY + layout.listH) {
                draggingScrollbar = true;
                dragScrollbarTo(my);
                return true;
            }
            for (Section s : Section.values()) {
                if (inside(mx, my, categoryRect(s.ordinal()))) {
                    selectSection(s);
                    return true;
                }
            }
            if (inside(mx, my, doneRect())) {
                onClose();
                return true;
            }
            if (inside(mx, my, vanillaRect())) {
                minecraft.setScreen(new VideoSettingsScreen(
                        this, minecraft, minecraft.options));
                return true;
            }
            if (!searching() && inside(mx, my, resetSectionRect())) {
                if (RowDefaults.resetSection(section, opt)) {
                    opt.save();
                    diagnostics = null;
                    if (sectionHasRestartRow()) restartPending = true;
                    refreshItems(false);
                }
                return true;
            }
            int index = itemAt(mx, my);
            if (index >= 0 && items.get(index) instanceof RowItem item
                    && item.actionable()) {
                focusIndex = index;
                unfocusSearch();
                if (item.modified() && RowDefaults.resettable(item.row().id())
                        && mx >= layout.resetX()) {
                    resetRow(item.row());
                } else {
                    activate(item.row());
                }
                return true;
            }
        }
        boolean handled = super.mouseClicked(mx, my, button);
        if (!handled) unfocusSearch();
        return handled;
    }

    @Override public boolean mouseDragged(double mx, double my, int button,
                                          double dragX, double dragY) {
        if (draggingScrollbar) {
            dragScrollbarTo(my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mx, my, button);
    }

    private void dragScrollbarTo(double my) {
        int[] thumb = thumbRect();
        if (thumb == null) return;
        double trackH = layout.listH - thumb[3];
        if (trackH <= 0) return;
        double frac = (my - layout.listY - thumb[3] / 2.0) / trackH;
        scrollTarget = clampScroll(frac * maxScroll());
        scroll = scrollTarget; // dragging tracks the mouse directly
    }

    @Override public boolean mouseScrolled(double mx, double my,
                                           double scrollX, double scrollY) {
        if (mx >= layout.contentX && mx < layout.panelX + layout.panelW
                && my >= layout.listY && my < layout.listY + layout.listH) {
            scrollTarget = clampScroll(scrollTarget - scrollY * SettingsLayout.ROW_H);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        if (key == InputConstants.KEY_ESCAPE && searchFocused) {
            unfocusSearch();
            return true;
        }
        if (key == InputConstants.KEY_F && hasControlDown()) {
            focusSearch();
            return true;
        }
        if (!searchFocused) {
            switch (key) {
                case InputConstants.KEY_DOWN -> { moveFocus(1); return true; }
                case InputConstants.KEY_UP -> { moveFocus(-1); return true; }
                case InputConstants.KEY_PAGE_DOWN -> {
                    scrollTarget = clampScroll(scrollTarget + layout.listH);
                    return true;
                }
                case InputConstants.KEY_PAGE_UP -> {
                    scrollTarget = clampScroll(scrollTarget - layout.listH);
                    return true;
                }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER,
                     InputConstants.KEY_SPACE -> {
                    if (focusIndex >= 0
                            && items.get(focusIndex) instanceof RowItem item
                            && item.actionable()) {
                        activate(item.row());
                        return true;
                    }
                }
                default -> { }
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char c, int modifiers) {
        if (c == '/' && (searchBox == null || !searchBox.isFocused())) {
            focusSearch();
            return true;
        }
        return super.charTyped(c, modifiers);
    }

    private void moveFocus(int delta) {
        focusVisible = true;
        int i = focusIndex;
        for (int step = 0; step < items.size(); step++) {
            i += delta;
            if (i < 0 || i >= items.size()) return;
            if (items.get(i) instanceof RowItem item && item.actionable()) {
                focusIndex = i;
                ensureVisible(i);
                return;
            }
        }
    }

    private void ensureVisible(int index) {
        int top = itemOffsets[index];
        int bottom = top + items.get(index).height();
        if (top < scrollTarget) scrollTarget = clampScroll(top);
        else if (bottom > scrollTarget + layout.listH) {
            scrollTarget = clampScroll(bottom - layout.listH);
        }
    }

    private void focusSearch() {
        if (searchBox != null) {
            setFocused(searchBox);
            searchBox.setFocused(true);
        }
    }

    private void unfocusSearch() {
        if (searchBox != null) searchBox.setFocused(false);
        setFocused(null);
    }

    private void selectSection(Section s) {
        section = s;
        if (searching()) {
            query = "";
            searchBox.setValue("");
            layoutSearchBox();
        }
        unfocusSearch();
        if (s == Section.DIAGNOSTICS && diagnostics == null) {
            diagnostics = DiagnosticsSnapshot.collect(opt);
        }
        focusIndex = -1;
        scroll = scrollTarget = 0;
        refreshItems(false);
    }

    private boolean sectionHasRestartRow() {
        for (Row row : ChronicExtraScreenModel.rows(section, opt)) {
            if (row.requiresRestart() && RowDefaults.resettable(row.id())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------- actions

    /** Same activation semantics as the old screen: vanilla rows edit
     *  vanilla options, refresh recollects, model rows go through
     *  {@link ChronicExtraScreenModel#activate} and save immediately. */
    private void activate(Row row) {
        switch (row.id()) {
            case "vanilla_render_distance" -> {
                int v = minecraft.options.renderDistance().get();
                minecraft.options.renderDistance().set(v >= 16 ? 4 : v + 2);
                minecraft.options.save();
            }
            case "vanilla_particles" -> {
                ParticleStatus[] v = ParticleStatus.values();
                minecraft.options.particles().set(
                        v[(minecraft.options.particles().get().ordinal() + 1) % v.length]);
                minecraft.options.save();
            }
            case "vanilla_clouds" -> {
                CloudStatus[] v = CloudStatus.values();
                minecraft.options.cloudStatus().set(
                        v[(minecraft.options.cloudStatus().get().ordinal() + 1) % v.length]);
                minecraft.options.save();
            }
            case "diagnostics_refresh" -> diagnostics = DiagnosticsSnapshot.collect(opt);
            default -> {
                if (ChronicExtraScreenModel.activate(row.id(), opt).changed()) {
                    opt.save();
                    diagnostics = null;
                    if (row.requiresRestart()) restartPending = true;
                }
            }
        }
        refreshItems(false);
    }

    private void resetRow(Row row) {
        if (RowDefaults.reset(row.id(), opt)) {
            opt.save();
            diagnostics = null;
            if (row.requiresRestart()) restartPending = true;
            refreshItems(false);
        }
    }

    @Override public void onClose() {
        opt.save();
        minecraft.setScreen(parent);
    }

    // -------------------------------------------------------------- helpers

    private String truncate(String text, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (font.width(text) <= maxWidth) return text;
        String cut = font.plainSubstrByWidth(text, maxWidth - font.width("…"));
        return cut.stripTrailing() + "…";
    }

    private void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static boolean inside(double mx, double my, int[] r) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }
}
