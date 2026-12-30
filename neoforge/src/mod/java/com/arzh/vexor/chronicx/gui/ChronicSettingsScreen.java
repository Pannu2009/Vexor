package com.arzh.vexor.chronicx.gui;

import com.arzh.chronicx.config.ChronicConfig;
import com.arzh.chronicx.gui.GuiLayout;
import com.arzh.chronicx.gui.SettingDescriptor;
import com.arzh.chronicx.gui.SettingsCatalog;
import com.arzh.chronicx.gui.SettingsSession;
import com.arzh.chronicx.lanec.gui.ScreenModel;
import com.arzh.chronicx.lanec.gui.SettingRow;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * NeoForge client screen for ChronicX settings, driven entirely by the
 * pure chronicx models: {@link SettingsSession} holds the draft,
 * {@link ScreenModel} holds tabs/search/focus/scroll/dirty-close state,
 * {@link GuiLayout} supplies scrollbar math. This class only renders
 * widgets and forwards input; it owns no setting logic.
 *
 * <p>Observe-mode contract: opening or editing this screen changes
 * nothing live. Edits accumulate in the session draft; only an explicit
 * Apply hands a {@link SettingsSession.Applied} to the host callback,
 * which decides whether/how to persist and re-mesh. Nothing here
 * registers itself (no keybind, no menu hook) — the host opens it.
 *
 * <p>Labels use the catalog's {@code chronicx.options.<id>} translation
 * keys; until lang entries land they render as keys, which is visible
 * but harmless. Own code for Vexor 26.20 ChronicX integration.
 */
public final class ChronicSettingsScreen extends Screen {

    private static final int ROW_HEIGHT = 24;
    private static final int ROW_SPACING = 2;
    private static final int CONTROL_WIDTH = 150;
    private static final int HEADER_HEIGHT = 58;
    private static final int FOOTER_HEIGHT = 36;

    private final Screen parent;
    private final SettingsSession session;
    private final Consumer<SettingsSession.Applied> onApply;

    private ScreenModel model;          // built in init() once height is known
    private EditBox searchBox;
    private Button applyButton;
    private boolean confirmClose;       // mirrors model CONFIRM_CLOSE for rendering

    public ChronicSettingsScreen(Screen parent, ChronicConfig initial,
                                 Consumer<SettingsSession.Applied> onApply) {
        super(Component.translatable("chronicx.options.title"));
        this.parent = parent;
        this.session = new SettingsSession(Objects.requireNonNull(initial, "initial"));
        this.onApply = Objects.requireNonNull(onApply, "onApply");
    }

    /** Observe-mode convenience: edits apply to the draft only, host ignores result. */
    public ChronicSettingsScreen(Screen parent) {
        this(parent, ChronicConfig.defaults(), applied -> { });
    }

    // ---- layout helpers ---------------------------------------------------

    private int listWidth() {
        return Math.min(420, this.width - 32);
    }

    private int listLeft() {
        return (this.width - listWidth()) / 2;
    }

    private int listTop() {
        return HEADER_HEIGHT;
    }

    private int listBottom() {
        return this.height - FOOTER_HEIGHT;
    }

    private int rowsThatFit() {
        int viewport = Math.max(ROW_HEIGHT, listBottom() - listTop());
        return Math.max(1, GuiLayout.visibleRowCount(viewport, ROW_HEIGHT, ROW_SPACING));
    }

    // ---- widget construction ----------------------------------------------

    @Override
    protected void init() {
        if (model == null) {
            model = new ScreenModel(SettingRows.fromCatalog(), rowsThatFit());
        }
        rebuildAllWidgets();
    }

    /**
     * Rebuilds every widget from model+session state. Called after any
     * state change (tab, search, scroll, edit) instead of mutating
     * widgets in place, so the screen can never drift from the models.
     */
    private void rebuildAllWidgets() {
        clearWidgets();
        int left = listLeft();
        int width = listWidth();

        if (confirmClose) {
            buildConfirmCloseWidgets();
            return;
        }

        // Search box (value/focus preserved across rebuilds).
        String searchValue = searchBox == null ? model.search() : searchBox.getValue();
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        searchBox = new EditBox(this.font, left, 30, width, 18,
                Component.translatable("chronicx.options.search"));
        searchBox.setHint(Component.translatable("chronicx.options.search"));
        searchBox.setValue(searchValue);
        searchBox.setResponder(text -> {
            if (!text.equals(model.search())) {
                model.setSearch(text);
                rebuildAllWidgets();
            }
        });
        addRenderableWidget(searchBox);
        if (searchFocused) {
            setFocused(searchBox);
            searchBox.setFocused(true);
        }

        // Tab buttons.
        ScreenModel.Tab[] tabs = ScreenModel.Tab.values();
        int tabWidth = width / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            ScreenModel.Tab tab = tabs[i];
            Button button = Button.builder(tabLabel(tab), b -> {
                        model.setTab(tab);
                        rebuildAllWidgets();
                    })
                    .bounds(left + i * tabWidth, HEADER_HEIGHT - 22, tabWidth - 2, 18)
                    .build();
            button.active = model.tab() != tab;
            addRenderableWidget(button);
        }

        // One control per visible row; labels are drawn in render().
        List<SettingRow> visible = model.visibleWindow();
        int fit = Math.min(visible.size(), rowsThatFit());
        for (int i = 0; i < fit; i++) {
            SettingRow row = visible.get(i);
            int y = listTop() + GuiLayout.rowTop(i, ROW_HEIGHT, ROW_SPACING, 0);
            int controlX = left + width - CONTROL_WIDTH;
            addRenderableWidget(controlFor(row, controlX, y));
        }

        // Footer: Apply / Reset / Done.
        int footerY = this.height - 28;
        int buttonWidth = (width - 8) / 3;
        applyButton = Button.builder(
                        Component.translatable("chronicx.options.apply"),
                        b -> handleIntent(model.requestApply()))
                .bounds(left, footerY, buttonWidth, 20)
                .build();
        applyButton.active = model.applyEnabled();
        addRenderableWidget(applyButton);
        addRenderableWidget(Button.builder(
                        Component.translatable("chronicx.options.reset"),
                        b -> handleIntent(model.requestReset()))
                .bounds(left + buttonWidth + 4, footerY, buttonWidth, 20)
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(left + 2 * (buttonWidth + 4), footerY, buttonWidth, 20)
                .build());
    }

    private void buildConfirmCloseWidgets() {
        int width = Math.min(320, this.width - 32);
        int left = (this.width - width) / 2;
        int y = this.height / 2 - 10;
        addRenderableWidget(Button.builder(
                        Component.translatable("chronicx.options.apply_and_close"),
                        b -> handleIntent(model.resolveClose(ScreenModel.CloseChoice.APPLY)))
                .bounds(left, y, width, 20).build());
        addRenderableWidget(Button.builder(
                        Component.translatable("chronicx.options.discard"),
                        b -> handleIntent(model.resolveClose(ScreenModel.CloseChoice.DISCARD)))
                .bounds(left, y + 24, width, 20).build());
        addRenderableWidget(Button.builder(
                        Component.translatable("chronicx.options.keep_editing"),
                        b -> handleIntent(model.resolveClose(ScreenModel.CloseChoice.KEEP_EDITING)))
                .bounds(left, y + 48, width, 20).build());
    }

    private Component tabLabel(ScreenModel.Tab tab) {
        return Component.translatable("chronicx.options.tab." + tab.name().toLowerCase());
    }

    private net.minecraft.client.gui.components.AbstractWidget controlFor(
            SettingRow row, int x, int y) {
        SettingDescriptor descriptor = SettingsCatalog.byId(row.id());
        return switch (row.kind()) {
            case TOGGLE -> Button.builder(toggleLabel(row.id()), b -> {
                        boolean current = (Boolean) session.getValue(row.id());
                        session.setValue(row.id(), !current);
                        afterEdit();
                    })
                    .bounds(x, y, CONTROL_WIDTH, 20).build();
            case CYCLE -> Button.builder(cycleLabel(row.id()), b -> {
                        session.cycleEnum(row.id());
                        afterEdit();
                    })
                    .bounds(x, y, CONTROL_WIDTH, 20).build();
            case SLIDER -> new IntSlider(x, y, CONTROL_WIDTH, 20, descriptor);
        };
    }

    private Component toggleLabel(String id) {
        return (Boolean) session.getValue(id)
                ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    private Component cycleLabel(String id) {
        String value = (String) session.getValue(id);
        return Component.translatable(
                "chronicx.options." + id + "." + value.toLowerCase());
    }

    /** Slider over an INT_RANGE descriptor; writes through to the draft live. */
    private final class IntSlider extends AbstractSliderButton {
        private final SettingDescriptor descriptor;

        IntSlider(int x, int y, int width, int height, SettingDescriptor descriptor) {
            super(x, y, width, height, Component.empty(),
                    fraction(descriptor, (Integer) session.getValue(descriptor.id())));
            this.descriptor = descriptor;
            updateMessage();
        }

        private static double fraction(SettingDescriptor d, int value) {
            return d.max() == d.min() ? 0.0
                    : (double) (value - d.min()) / (d.max() - d.min());
        }

        private int intValue() {
            int span = descriptor.max() - descriptor.min();
            return descriptor.min() + (int) Math.round(this.value * span);
        }

        @Override
        protected void updateMessage() {
            int v = intValue();
            // worker_threads 0 means "auto" in ChronicConfig.
            String text = SettingsCatalog.WORKER_THREADS.equals(descriptor.id()) && v == 0
                    ? "Auto" : Integer.toString(v);
            setMessage(Component.literal(text));
        }

        @Override
        protected void applyValue() {
            session.setValue(descriptor.id(), intValue());
            syncDirty();
            if (applyButton != null) {
                applyButton.active = model.applyEnabled();
            }
        }
    }

    // ---- state plumbing -----------------------------------------------------

    /** Push session dirty state into the screen model, then redraw widgets. */
    private void afterEdit() {
        syncDirty();
        rebuildAllWidgets();
    }

    private void syncDirty() {
        List<String> changed = session.changedIds();
        for (SettingDescriptor d : SettingsCatalog.all()) {
            model.setChanged(d.id(), changed.contains(d.id()));
        }
    }

    private void handleIntent(ScreenModel.Intent intent) {
        switch (intent) {
            case NONE -> {
                confirmClose = model.state() == ScreenModel.State.CONFIRM_CLOSE;
                rebuildAllWidgets();
            }
            case APPLY -> {
                onApply.accept(session.apply());
                model.markClean();
                rebuildAllWidgets();
            }
            case APPLY_AND_CLOSE -> {
                onApply.accept(session.apply());
                closeToParent();
            }
            case DISCARD_AND_CLOSE -> {
                session.cancel();
                closeToParent();
            }
            case CLOSE -> closeToParent();
            case RESET_DRAFT -> {
                session.resetToDefaults();
                afterEdit();
            }
        }
    }

    private void closeToParent() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        if (model == null) {
            closeToParent();
            return;
        }
        if (confirmClose) {
            handleIntent(model.resolveClose(ScreenModel.CloseChoice.KEEP_EDITING));
            confirmClose = false;
            rebuildAllWidgets();
            return;
        }
        handleIntent(model.requestClose());
    }

    // ---- input ----------------------------------------------------------------

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        if (!confirmClose && scrollY != 0) {
            model.scrollBy(scrollY < 0 ? 1 : -1);
            rebuildAllWidgets();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!confirmClose && (searchBox == null || !searchBox.isFocused())) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_DOWN -> { model.moveFocus(1); rebuildAllWidgets(); return true; }
                case GLFW.GLFW_KEY_UP -> { model.moveFocus(-1); rebuildAllWidgets(); return true; }
                case GLFW.GLFW_KEY_PAGE_DOWN -> { model.pageFocus(1); rebuildAllWidgets(); return true; }
                case GLFW.GLFW_KEY_PAGE_UP -> { model.pageFocus(-1); rebuildAllWidgets(); return true; }
                case GLFW.GLFW_KEY_HOME -> { model.focusFirst(); rebuildAllWidgets(); return true; }
                case GLFW.GLFW_KEY_END -> { model.focusLast(); rebuildAllWidgets(); return true; }
                default -> { }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- rendering --------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);

        if (confirmClose) {
            graphics.fill(0, 0, this.width, this.height, 0xA0000000);
            graphics.drawCenteredString(this.font,
                    Component.translatable("chronicx.options.confirm_close"),
                    this.width / 2, this.height / 2 - 32, 0xFFFFFF);
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }

        // Row labels + focus/dirty markers; controls render via super.
        List<SettingRow> visible = model.visibleWindow();
        int fit = Math.min(visible.size(), rowsThatFit());
        int left = listLeft();
        int focusedVisible = model.focusIndex() - model.scrollOffset();
        for (int i = 0; i < fit; i++) {
            SettingRow row = visible.get(i);
            int y = listTop() + GuiLayout.rowTop(i, ROW_HEIGHT, ROW_SPACING, 0);
            if (i == focusedVisible) {
                graphics.fill(left - 2, y - 1, left + listWidth() + 2, y + 21, 0x33FFFFFF);
            }
            String marker = model.isChanged(row.id()) ? "* " : "";
            graphics.drawString(this.font,
                    Component.literal(marker).append(Component.translatable(row.labelKey())),
                    left + 2, y + 6, model.isChanged(row.id()) ? 0xFFFFAA : 0xFFFFFF);
        }
        if (visible.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("chronicx.options.no_results"),
                    this.width / 2, listTop() + 12, 0xAAAAAA);
        }

        drawScrollbar(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        // Tooltip for the hovered row's label area.
        int labelRight = left + listWidth() - CONTROL_WIDTH - 4;
        if (mouseX >= left && mouseX <= labelRight
                && mouseY >= listTop() && mouseY < listBottom()) {
            int index = (mouseY - listTop()) / (ROW_HEIGHT + ROW_SPACING);
            if (index >= 0 && index < fit) {
                graphics.renderTooltip(this.font,
                        Component.translatable(visible.get(index).tooltipKey()),
                        mouseX, mouseY);
            }
        }
    }

    private void drawScrollbar(GuiGraphics graphics) {
        int total = model.filtered().size();
        int viewportHeight = listBottom() - listTop();
        int contentHeight = GuiLayout.contentHeight(total, ROW_HEIGHT, ROW_SPACING);
        if (contentHeight <= viewportHeight) {
            return;
        }
        int trackX = listLeft() + listWidth() + 4;
        int thumbHeight = GuiLayout.thumbHeight(viewportHeight, contentHeight, viewportHeight);
        int scrollPx = model.scrollOffset() * (ROW_HEIGHT + ROW_SPACING);
        int thumbTop = GuiLayout.thumbTop(viewportHeight, contentHeight, viewportHeight, scrollPx);
        graphics.fill(trackX, listTop(), trackX + 3, listBottom(), 0x44FFFFFF);
        graphics.fill(trackX, listTop() + thumbTop,
                trackX + 3, listTop() + thumbTop + thumbHeight, 0xCCFFFFFF);
    }
}
