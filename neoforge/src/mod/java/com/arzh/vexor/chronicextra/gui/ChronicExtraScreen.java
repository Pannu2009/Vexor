package com.arzh.vexor.chronicextra.gui;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Row;
import com.arzh.vexor.chronicextra.ChronicExtraScreenModel.Section;
import com.arzh.vexor.chronicextra.DiagnosticsSnapshot;
import java.util.List;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * ChronicExtra settings screen: Performance / Memory / Compatibility /
 * Diagnostics tabs over {@link ChronicExtraScreenModel}. Own code, vanilla
 * widgets only. The model owns row contents and click behaviour; this
 * screen renders, pages long sections, handles the vanilla-option rows,
 * and draws the diagnostics lines under the Diagnostics tab.
 */
public final class ChronicExtraScreen extends Screen {
    private static final int PAGE_ROWS = 7;
    private final Screen parent;
    private final ChronicExtraOptions opt = ChronicExtraOptions.get();
    private Section section = Section.PERFORMANCE;
    private int page;
    private DiagnosticsSnapshot diagnostics;

    public ChronicExtraScreen(Screen parent) {
        super(Component.literal("Vexor — ChronicExtra"));
        this.parent = parent;
    }

    public static Screen create(Screen parent) { return new ChronicExtraScreen(parent); }

    @Override protected void init() {
        int w = 260, x = (width - w) / 2, y = 36;
        Section[] sections = Section.values();
        int tabW = w / sections.length;
        for (int i = 0; i < sections.length; i++) {
            Section s = sections[i];
            String label = (s == section ? "[" + s.title + "]" : s.title);
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                section = s; page = 0; rebuildWidgets();
            }).bounds(x + i * tabW, y, tabW - 2, 20).build());
        }
        y += 28;

        List<Row> rows = ChronicExtraScreenModel.rows(section, opt);
        int pages = Math.max(1, (rows.size() + PAGE_ROWS - 1) / PAGE_ROWS);
        page = Math.min(page, pages - 1);
        for (Row row : rows.subList(page * PAGE_ROWS,
                Math.min(rows.size(), (page + 1) * PAGE_ROWS))) {
            String label = row.label() + (row.requiresRestart() ? " *" : "");
            Button button = Button.builder(Component.literal(label),
                    b -> onRow(row)).bounds(x, y, w, 20).build();
            button.active = row.kind() != ChronicExtraScreenModel.Kind.INFO;
            addRenderableWidget(button);
            y += 24;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(
                    Component.literal("Page " + (page + 1) + "/" + pages + " — next"),
                    b -> { page = (page + 1) % pages; rebuildWidgets(); })
                    .bounds(x, y, w, 20).build());
            y += 24;
        }
        if (section == Section.DIAGNOSTICS && diagnostics == null) {
            diagnostics = DiagnosticsSnapshot.collect(opt);
        }
        addRenderableWidget(Button.builder(Component.literal("Vanilla video settings"),
                b -> minecraft.setScreen(new VideoSettingsScreen(this, minecraft, minecraft.options)))
                .bounds(x, height - 52, w, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(x, height - 28, w, 20).build());
    }

    private void onRow(Row row) {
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
                }
            }
        }
        rebuildWidgets();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        g.drawCenteredString(font,
                Component.literal("* applies after restart"
                        + (opt.safeMode() ? "   SAFE MODE ON" : "")),
                width / 2, 24, opt.safeMode() ? 0xFFAA00 : 0xAAAAAA);
        if (section == Section.DIAGNOSTICS && diagnostics != null) {
            List<String> lines = diagnostics.lines(opt.diagnostics.verbose);
            int y = 64 + PAGE_ROWS * 24 + 8;
            for (String line : lines) {
                if (y > height - 60) break;
                g.drawString(font, line, (width - 260) / 2, y, 0xCCCCCC);
                y += 11;
            }
        }
    }

    @Override public void onClose() { opt.save(); minecraft.setScreen(parent); }
}
