package com.arzh.vexor.client.render.screen;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * VEXOR video settings screen.
 *
 * <p>Layout, top to bottom: title and search box in a header band; preset
 * buttons under it; category rail on the left with option rows filling the
 * rest; Apply/Done pinned to the bottom-right. All sizes derive from the
 * font height and a 12px page margin, and the row area scrolls when a
 * category (or a search) has more rows than fit.
 *
 * <p>Edits go to a {@link DraftSettings}. Apply commits the draft into the
 * live settings and runs the caller's apply hook (persistence + renderer
 * refresh live there), staying on screen. Done commits and closes. Esc
 * discards unapplied edits.
 */
public final class SettingsScreen extends Screen {

    private static final int MARGIN = 12;
    private static final int RAIL_WIDTH = 112;
    private static final int HEADER_HEIGHT = 58;
    private static final int FOOTER_HEIGHT = 34;
    private static final int ROW_GAP = 3;
    private static final int BUTTON_HEIGHT = 20;
    private static final int DIM = 0xC0101014;

    private final Screen parent;
    private final SettingsAccess live;
    private final Runnable onApply;
    private final DraftSettings draft;
    private final CategoryRail rail;
    private final List<OptionRow> rows = new ArrayList<>();

    private EditBox searchBox;
    private int scrollOffset;
    private boolean searching;
    // Search text is kept outside the widget: init() runs again on
    // every window resize and rebuilds widgets, and losing the query
    // (while `searching` stayed true) showed every option with the
    // category rail hidden.
    private String searchText = "";
    private final List<Button> presetButtons = new ArrayList<>();
    private QualityPreset lastPresetClicked;

    /**
     * @param parent  screen to return to on close (may be null)
     * @param live    live settings, adapted from core settings by platform
     * @param onApply hook run after each commit (save + refresh); may be null
     */
    public SettingsScreen(Screen parent, SettingsAccess live, Runnable onApply) {
        super(Component.translatable("vexor.screen.title"));
        this.parent = parent;
        // A null live object would NPE on Apply; a defaults draft is
        // the sane stand-in (edits then commit into the draft copy).
        this.live = live != null ? live : new DraftSettings();
        this.onApply = onApply != null ? onApply : () -> {};
        this.draft = new DraftSettings(live);
        this.rail = new CategoryRail(OptionCatalog.categories());
    }

    @Override
    protected void init() {
        int searchWidth = Math.min(220, width - MARGIN * 2);
        searchBox = new EditBox(font, width - MARGIN - searchWidth, MARGIN,
                searchWidth, BUTTON_HEIGHT,
                Component.translatable("vexor.screen.search"));
        searchBox.setHint(Component.translatable("vexor.screen.search"));
        searchBox.setValue(searchText);
        searching = !searchText.trim().isEmpty();
        searchBox.setResponder(text -> {
            searchText = text;
            searching = !text.trim().isEmpty();
            scrollOffset = 0;
            rebuildRows();
        });
        addRenderableWidget(searchBox);

        // Preset buttons in a row under the header, left-aligned.
        int presetY = MARGIN + BUTTON_HEIGHT + 8;
        int presetX = MARGIN;
        presetButtons.clear();
        for (QualityPreset preset : QualityPreset.values()) {
            int buttonWidth = font.width(Component.translatable(preset.labelKey()).getString()) + 24;
            Button presetButton = Button.builder(
                            Component.translatable(preset.labelKey()),
                            button -> {
                                PresetDeck.apply(preset, draft);
                                lastPresetClicked = preset;
                                refreshPresetButtons();
                                rebuildRows();
                            })
                    .bounds(presetX, presetY, buttonWidth, BUTTON_HEIGHT)
                    .build();
            presetButtons.add(presetButton);
            addRenderableWidget(presetButton);
            presetX += buttonWidth + 6;
        }
        refreshPresetButtons();

        int footerY = height - MARGIN - BUTTON_HEIGHT;
        addRenderableWidget(Button.builder(
                        Component.translatable("vexor.screen.apply"),
                        button -> commit())
                .bounds(width - MARGIN - 164, footerY, 80, BUTTON_HEIGHT)
                .build());
        addRenderableWidget(Button.builder(
                        Component.translatable("vexor.screen.done"),
                        button -> {
                            commit();
                            onClose();
                        })
                .bounds(width - MARGIN - 80, footerY, 80, BUTTON_HEIGHT)
                .build());

        rail.place(MARGIN, HEADER_HEIGHT, RAIL_WIDTH);
        rebuildRows();
    }

    /**
     * Grey out the last-clicked preset button so the screen shows
     * which bundle the draft currently holds. Any manual row edit
     * clears it (the draft is then a modified/custom bundle).
     */
    private void refreshPresetButtons() {
        QualityPreset[] presets = QualityPreset.values();
        for (int i = 0; i < presetButtons.size() && i < presets.length; i++) {
            presetButtons.get(i).active = presets[i] != lastPresetClicked;
        }
    }

    private void commit() {
        draft.commitTo(live);
        onApply.run();
    }

    private void rebuildRows() {
        rows.clear();
        List<OptionCatalog.Option> visible = searching
                ? OptionCatalog.search(searchBox.getValue())
                : OptionCatalog.inCategory(rail.selected().id());
        for (OptionCatalog.Option option : visible) {
            rows.add(new OptionRow(option, draft));
        }
        scrollOffset = clampScroll(scrollOffset);
        layoutRows();
    }

    private int rowsX() {
        return MARGIN + RAIL_WIDTH + 10;
    }

    private int rowsWidth() {
        // Never negative on a narrow window; rows may clip, layout math
        // (scissor, hit-testing) must not invert.
        return Math.max(80, width - rowsX() - MARGIN);
    }

    private int rowsTop() {
        return HEADER_HEIGHT;
    }

    private int rowsViewportHeight() {
        return height - HEADER_HEIGHT - FOOTER_HEIGHT;
    }

    private int rowsContentHeight() {
        return rows.size() * (OptionRow.ROW_HEIGHT + ROW_GAP) - ROW_GAP;
    }

    private int clampScroll(int offset) {
        int max = Math.max(0, rowsContentHeight() - rowsViewportHeight());
        return Math.max(0, Math.min(max, offset));
    }

    private void layoutRows() {
        int y = rowsTop() - scrollOffset;
        for (OptionRow row : rows) {
            row.place(rowsX(), y, rowsWidth());
            y += OptionRow.ROW_HEIGHT + ROW_GAP;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, DIM);
        graphics.drawString(font, title, MARGIN, MARGIN + 6, 0xFFFFFFFF, false);
        if (!searching) {
            rail.render(graphics, font, mouseX, mouseY);
        }
        // Rows clipped to the viewport band between header and footer.
        graphics.enableScissor(rowsX(), rowsTop(), rowsX() + rowsWidth(),
                rowsTop() + rowsViewportHeight());
        for (OptionRow row : rows) {
            row.render(graphics, font, mouseX, mouseY);
        }
        graphics.disableScissor();
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!searching && rail.click(mouseX, mouseY)) {
            scrollOffset = 0;
            rebuildRows();
            return true;
        }
        if (mouseY >= rowsTop() && mouseY < rowsTop() + rowsViewportHeight()) {
            for (OptionRow row : rows) {
                if (row.click(mouseX, mouseY, button)) {
                    if (lastPresetClicked != null) {
                        lastPresetClicked = null;
                        refreshPresetButtons();
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (mouseX >= rowsX() && mouseY >= rowsTop()
                && mouseY < rowsTop() + rowsViewportHeight()) {
            // One wheel notch moves roughly two rows.
            scrollOffset = clampScroll(scrollOffset - (int) Math.round(scrollY * 2
                    * (OptionRow.ROW_HEIGHT + ROW_GAP)));
            layoutRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        // Unapplied draft edits are discarded by simply dropping the draft.
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
