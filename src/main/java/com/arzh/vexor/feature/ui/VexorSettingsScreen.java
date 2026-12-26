package com.arzh.vexor.feature.ui;

import com.arzh.vexor.config.ConfigWriteLogic;
import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.feature.adaptive.AdaptiveEngine;
import com.arzh.vexor.feature.adaptive.AdaptiveLogic;
import com.arzh.vexor.feature.adaptive.PresetLogic;
import com.arzh.vexor.feature.ui.SettingsLogic.Kind;
import com.arzh.vexor.feature.ui.SettingsLogic.OptionDef;
import com.arzh.vexor.feature.ui.SettingsLogic.Tab;
import com.arzh.vexor.feature.ui.SettingsLogic.Values;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * VEXOR settings screen — own layout and code (provenance eligibility
 * OPEN, see PROVENANCE.md; no clean-room claim): one centred
 * column, search box on top, a plain tab strip under it, then full-width
 * rows (words on the left, control on the right) over a smooth-scrolling
 * list. No textures or assets; everything is flat fills and vanilla
 * widgets. Behaviour only is familiar: tabs, toggles, sliders, search and
 * autosave.
 *
 * <p><b>Autosave:</b> every change is written into the
 * {@code VexorConfig} volatile snapshot (applies live) and persisted
 * per-field to the TOML config via {@code VexorConfig.persistField} —
 * never wholesale, so unrelated fields and external edits are not
 * overwritten. "Saved" is shown only when the write verifiably landed;
 * a failed write is shown live-only, stays dirty, and is retried.
 * Slider writes are debounced ({@link ConfigWriteLogic.Debouncer});
 * closing the screen flushes any pending field and cancels any staged
 * adaptive diff. The Adaptive tab stages an exact preset diff first
 * (Balanced = the analysis recommendation) and only applies that diff
 * on Confirm while it is fresh; Undo restores only fields the apply
 * changed and never clobbers later manual changes. While the adaptive
 * module is gated (safe mode / kill list / compat), the engine blocks
 * staging, applying and undo.
 *
 * <p>Safe mode and the early kill list still win over these switches
 * ({@code VexorConfig.moduleAllowed}); a blocked row is labelled as such
 * but stays editable, so the value is ready when the gate lifts. The
 * XP-orb options are COMMON config: in single-player they apply live, on
 * a dedicated server the server's own config decides and this screen only
 * changes the local snapshot.
 *
 * <p>Client-only class: never reference it from common code, or a
 * dedicated server will try to load client classes. Registered as the
 * mod-list config screen from {@code VexorClientMod}.
 */
public final class VexorSettingsScreen extends Screen {

    private static final int ROW_HEIGHT = 38;
    private static final int CONTROL_HEIGHT = 20;
    private static final long WHITELIST_AUTOSAVE_DELAY_MS = 400L;

    // Flat own palette: charcoal panel, warm amber accent.
    private static final int PANEL_FILL = 0xE61A1C1E;
    private static final int PANEL_EDGE = 0xFF3A3F44;
    private static final int ROW_DIVIDER = 0xFF2A2E33;
    private static final int TEXT_MAIN = 0xFFF2F2F2;
    private static final int TEXT_DIM = 0xFF9AA3AB;
    private static final int ACCENT = 0xFFE8A33D;
    private static final int BLOCKED = 0xFFE0653D;

    private final Screen parent;

    private Values values;
    private Tab selectedTab = Tab.CULLING;
    private String query = "";
    private String status = "Changes apply live; save result shown per change.";
    private boolean firstInit = true;
    private boolean building;

    private double scroll;
    private double targetScroll;
    private long lastFrameMs;
    private boolean draggingScrollbar;

    private EditBox searchBox;
    private final List<Button> tabButtons = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private EditBox whitelistBox;
    private Object lastFocused;
    private boolean whitelistDirty;
    private long whitelistEditedMs;
    private final ConfigWriteLogic.Debouncer writeDebouncer =
            new ConfigWriteLogic.Debouncer();
    private final List<Button> adaptiveButtons = new ArrayList<>();
    private int tickCount;
    private List<String> adaptiveLines = List.of(
            "Adaptive: analyse this PC and modpack, then pick",
            "Fastest, Balanced or Best Video. You see the exact",
            "diff first; nothing applies until Confirm. Undo",
            "restores the previous VEXOR settings.");

    // Layout, recomputed in init() (also on resize).
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelBottom;
    private int listTop;
    private int listBottom;
    private int controlWidth;

    private record Row(OptionDef def, AbstractWidget widget) {}

    public VexorSettingsScreen(Screen parent) {
        super(Component.literal("VEXOR Settings"));
        this.parent = parent;
        this.values = readSnapshot();
    }

    // ------------------------------------------------------------------
    // Snapshot wiring (the only place this screen touches VexorConfig)
    // ------------------------------------------------------------------

    private static Values readSnapshot() {
        return new Values(
                VexorConfig.verboseLogging,
                VexorConfig.hideBehindWalls,
                VexorConfig.entityDrawDistance,
                VexorConfig.blockEntityDrawDistance,
                VexorConfig.distanceWhitelist,
                VexorConfig.hideBacks,
                VexorConfig.skipEmptyParticles,
                VexorConfig.skipTutorial,
                VexorConfig.skipFovEffectWhenOff,
                VexorConfig.hidePopups,
                VexorConfig.showRainAndSnow,
                VexorConfig.particleCapPer50ms,
                VexorConfig.mergeXpOrbs,
                VexorConfig.xpMergeRadius,
                VexorConfig.xpMaxValue,
                VexorConfig.immersiveRenderScaling);
    }

    /**
     * Autosave one field into the live snapshot. Field-by-field, never a
     * wholesale copy, so a config reload that landed while this screen was
     * open is not silently overwritten for unrelated options.
     */
    private void writeField(String id) {
        switch (id) {
            case "verbose_logging" -> VexorConfig.verboseLogging = values.verboseLogging();
            case "hide_behind_walls" -> VexorConfig.hideBehindWalls = values.hideBehindWalls();
            case "entity_draw_distance" ->
                    VexorConfig.entityDrawDistance = values.entityDrawDistance();
            case "block_entity_draw_distance" ->
                    VexorConfig.blockEntityDrawDistance = values.blockEntityDrawDistance();
            case "distance_whitelist" ->
                    VexorConfig.setDistanceWhitelist(values.distanceWhitelist());
            case "hide_backs" -> VexorConfig.hideBacks = values.hideBacks();
            case "skip_empty_particles" ->
                    VexorConfig.skipEmptyParticles = values.skipEmptyParticles();
            case "skip_tutorial" -> VexorConfig.skipTutorial = values.skipTutorial();
            case "skip_fov_effect_when_off" ->
                    VexorConfig.skipFovEffectWhenOff = values.skipFovEffectWhenOff();
            case "hide_popups" -> VexorConfig.hidePopups = values.hidePopups();
            case "show_rain_and_snow" ->
                    VexorConfig.showRainAndSnow = values.showRainAndSnow();
            case "particle_cap" -> VexorConfig.particleCapPer50ms = values.particleCapPer50ms();
            case "merge_xp_orbs" -> VexorConfig.mergeXpOrbs = values.mergeXpOrbs();
            case "xp_merge_radius" -> VexorConfig.xpMergeRadius = values.xpMergeRadius();
            case "xp_max_value" -> VexorConfig.xpMaxValue = values.xpMaxValue();
            case "immersive_render_scaling" ->
                    VexorConfig.immersiveRenderScaling = values.immersiveRenderScaling();
            default -> throw new IllegalArgumentException("unknown option id: " + id);
        }
    }

    /**
     * Immediate per-field save (toggles, text). Status says "saved" only
     * when the file write verifiably landed; a failed write is reported
     * live-only with the write queued for retry.
     */
    private void applyChange(String id, String statusText) {
        writeField(id);
        boolean saved = VexorConfig.persistField(id);
        status = statusText + (saved
                ? " (live, saved)"
                : " (live only — file save FAILED, queued for retry)");
    }

    /** Slider save: live now, TOML write debounced per field. */
    private void applySliderChange(String id, String statusText) {
        writeField(id);
        VexorConfig.markDirty(id); // reload must not clobber (R3-06)
        writeDebouncer.mark(id, System.currentTimeMillis());
        status = statusText;
    }

    private void flushPendingWrites() {
        // Failures stay queued in VexorConfig.pendingPersistFields for
        // retry (and are logged there); they are never reported as saved.
        for (String id : writeDebouncer.drainAll()) {
            VexorConfig.persistField(id);
        }
    }

    // ------------------------------------------------------------------
    // Construction
    // ------------------------------------------------------------------

    @Override
    protected void init() {
        flushWhitelist(); // resize rebuilds widgets; keep pending text edits
        clearWidgets();
        rows.clear();
        tabButtons.clear();
        whitelistBox = null;
        building = true;

        panelWidth = Math.min(this.width - 24, 540);
        panelX = (this.width - panelWidth) / 2;
        panelY = 12;
        panelBottom = this.height - 12;
        controlWidth = panelWidth < 400 ? 104 : 132;
        int innerX = panelX + 12;
        int innerWidth = panelWidth - 24;

        int searchY = panelY + 30;
        searchBox = new EditBox(this.font, innerX, searchY, innerWidth, 20,
                Component.literal("Search settings"));
        searchBox.setHint(Component.literal("Search all settings..."));
        searchBox.setMaxLength(64);
        searchBox.setValue(query);
        searchBox.setResponder(text -> {
            if (building) return;
            query = text;
            scroll = 0;
            targetScroll = 0;
            refreshTabLabels();
            buildRows();
        });
        addRenderableWidget(searchBox);

        int tabY = searchY + 26;
        Tab[] tabs = Tab.values();
        int tabWidth = innerWidth / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            Tab tab = tabs[i];
            int x = innerX + i * tabWidth;
            int w = i == tabs.length - 1 ? innerX + innerWidth - x : tabWidth - 4;
            Button button = Button.builder(tabLabel(tab), b -> selectTab(tab))
                    .bounds(x, tabY, w, 20)
                    .build();
            tabButtons.add(addRenderableWidget(button));
        }

        listTop = tabY + 28;
        listBottom = panelBottom - 40;

        int footerY = panelBottom - 30;
        addRenderableWidget(Button.builder(Component.literal("Reset shown"), b -> resetShown())
                .bounds(panelX + panelWidth - 12 - 170, footerY, 80, 20)
                .build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(panelX + panelWidth - 12 - 84, footerY, 84, 20)
                .build());

        buildRows();
        building = false;
        lastFrameMs = System.currentTimeMillis();
        if (firstInit) {
            setInitialFocus(searchBox);
            firstInit = false;
        }
    }

    private Component tabLabel(Tab tab) {
        boolean searching = !query.isBlank();
        String label = tab.label();
        if (!searching && tab == selectedTab) label = label.toUpperCase(java.util.Locale.ROOT);
        return Component.literal(label);
    }

    private void refreshTabLabels() {
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length && i < tabButtons.size(); i++) {
            tabButtons.get(i).setMessage(tabLabel(tabs[i]));
        }
    }

    private void selectTab(Tab tab) {
        flushWhitelist();
        selectedTab = tab;
        if (!query.isBlank()) {
            // Picking a tab is the way out of search results.
            query = "";
            building = true;
            searchBox.setValue("");
            building = false;
        }
        scroll = 0;
        targetScroll = 0;
        refreshTabLabels();
        buildRows();
    }

    private List<OptionDef> visibleOptions() {
        return query.isBlank()
                ? SettingsLogic.optionsForTab(selectedTab)
                : SettingsLogic.search(query);
    }

    /**
     * (Re)build the row controls. Rows are added with {@code addWidget}
     * (input + narration) but rendered manually inside a scissor clip, so
     * a half-scrolled row can never paint over the header or footer.
     */
    private void buildRows() {
        flushWhitelist();
        for (Row row : rows) removeWidget(row.widget());
        rows.clear();
        for (Button b : adaptiveButtons) removeWidget(b);
        adaptiveButtons.clear();
        whitelistBox = null;
        if (selectedTab == Tab.ADAPTIVE && query.isBlank()) {
            buildAdaptiveButtons();
        }

        int controlX = panelX + panelWidth - 12 - controlWidth - 8;
        for (OptionDef def : visibleOptions()) {
            AbstractWidget widget = switch (def.kind()) {
                case TOGGLE -> toggleButton(def, controlX);
                case INT_SLIDER, DOUBLE_SLIDER -> new OptionSlider(def, controlX);
                case TEXT -> whitelistField(def, controlX);
            };
            addWidget(widget);
            rows.add(new Row(def, widget));
        }
        targetScroll = SettingsLogic.clampScroll(
                targetScroll, contentHeight(), listHeight());
        scroll = SettingsLogic.clampScroll(scroll, contentHeight(), listHeight());
        positionRows();
    }


    /** Adaptive tab: analyse, stage a preset diff, confirm, undo. */
    private void buildAdaptiveButtons() {
        int innerX = panelX + 12;
        int innerWidth = panelWidth - 24;
        int w = (innerWidth - 8) / 2;
        String[] labels = {"Analyse PC + modpack", "Fastest", "Balanced",
                "Best Video", "Confirm apply", "Undo last apply"};
        for (int i = 0; i < labels.length; i++) {
            int x = innerX + (i % 2) * (w + 8);
            int y = listTop + 6 + (i / 2) * 26;
            final int index = i;
            Button button = Button.builder(Component.literal(labels[i]),
                    b -> adaptiveAction(index))
                    .bounds(x, y, w, CONTROL_HEIGHT)
                    .build();
            adaptiveButtons.add(addRenderableWidget(button));
        }
    }

    private void adaptiveAction(int index) {
        switch (index) {
            case 0 -> adaptiveLines = AdaptiveEngine.analyse().summaryLines();
            case 1 -> stageAdaptive(PresetLogic.Preset.BEST_FPS);
            case 2 -> stageAdaptive(PresetLogic.Preset.BALANCED);
            case 3 -> stageAdaptive(PresetLogic.Preset.BEST_LOOK);
            case 4 -> {
                adaptiveLines = AdaptiveEngine.confirm();
                values = readSnapshot();
            }
            case 5 -> {
                adaptiveLines = AdaptiveEngine.undo();
                values = readSnapshot();
            }
            default -> { }
        }
        status = "Adaptive";
    }

    private void stageAdaptive(PresetLogic.Preset preset) {
        if (AdaptiveEngine.lastAnalysis() == null) {
            AdaptiveEngine.analyse();
        }
        // Engine enforces the adaptive gate, Balanced -> recommendation,
        // exact staged diff and expiry; the screen only shows its lines.
        adaptiveLines = AdaptiveEngine.stage(preset).lines();
    }

    private Button toggleButton(OptionDef def, int x) {
        Button button = Button.builder(
                        Component.literal(SettingsLogic.formatBool(
                                SettingsLogic.getBool(values, def.id()))),
                        b -> {
                            boolean next = !SettingsLogic.getBool(values, def.id());
                            values = SettingsLogic.withBool(values, def.id(), next);
                            b.setMessage(Component.literal(SettingsLogic.formatBool(next)));
                            applyChange(def.id(),
                                    def.label() + ": " + SettingsLogic.formatBool(next));
                        })
                .bounds(x, listTop, controlWidth, CONTROL_HEIGHT)
                .build();
        return button;
    }

    private EditBox whitelistField(OptionDef def, int x) {
        EditBox box = new EditBox(this.font, x, listTop, controlWidth, CONTROL_HEIGHT,
                Component.literal(def.label()));
        box.setHint(Component.literal("minecraft:villager, ..."));
        box.setMaxLength(512);
        building = true;
        box.setValue(SettingsLogic.formatWhitelist(values.distanceWhitelist()));
        building = false;
        box.setResponder(text -> {
            if (building) return;
            whitelistDirty = true;
            whitelistEditedMs = System.currentTimeMillis();
        });
        whitelistBox = box;
        return box;
    }

    /** Debounced autosave for the text field; also flushed on close/tab. */
    private void flushWhitelist() {
        if (!whitelistDirty || whitelistBox == null) return;
        whitelistDirty = false;
        String text = whitelistBox.getValue();
        values = SettingsLogic.withWhitelist(values, SettingsLogic.parseWhitelist(text));
        int dropped = SettingsLogic.whitelistDroppedCount(text);
        applyChange("distance_whitelist",
                "Always-draw list"
                        + (dropped > 0 ? " — " + dropped + " invalid entr"
                                + (dropped == 1 ? "y" : "ies") + " ignored" : ""));
    }

    private void resetShown() {
        flushWhitelist();
        List<OptionDef> shown = visibleOptions();
        values = SettingsLogic.withDefaults(values, shown);
        int failed = 0;
        for (OptionDef def : shown) {
            writeField(def.id());
            if (!VexorConfig.persistField(def.id())) failed++;
        }
        status = "Reset " + shown.size() + " shown setting"
                + (shown.size() == 1 ? "" : "s") + " to defaults"
                + (failed == 0 ? " (live, saved)."
                        : " (live only — file save FAILED for " + failed
                                + " setting" + (failed == 1 ? "" : "s")
                                + ", queued for retry).");
        buildRows();
    }

    /** Slider bound to one numeric option; drags autosave immediately. */
    private final class OptionSlider extends AbstractSliderButton {
        private final OptionDef def;

        OptionSlider(OptionDef def, int x) {
            super(x, listTop, controlWidth, CONTROL_HEIGHT, Component.empty(),
                    SettingsLogic.fractionFor(
                            SettingsLogic.getNumber(values, def.id()), def));
            this.def = def;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (def == null) return; // super-constructor safety
            double shown = SettingsLogic.valueFromFraction(this.value, def);
            // Before the first drag, show the stored value as-is: a
            // hand-edited config value off the step grid must not appear
            // to change just because the screen opened.
            double stored = SettingsLogic.getNumber(values, def.id());
            if (Double.compare(shown, SettingsLogic.snap(stored, def)) == 0) {
                shown = stored;
            }
            setMessage(Component.literal(SettingsLogic.formatNumber(def, shown)));
        }

        @Override
        protected void applyValue() {
            double next = SettingsLogic.valueFromFraction(this.value, def);
            if (Double.compare(next, SettingsLogic.getNumber(values, def.id())) == 0) {
                return;
            }
            values = SettingsLogic.withNumber(values, def.id(), next);
            applySliderChange(def.id(), def.label() + ": "
                    + SettingsLogic.formatNumber(def, next) + " (live, saving)");
        }
    }

    // ------------------------------------------------------------------
    // Layout helpers
    // ------------------------------------------------------------------

    private int listHeight() {
        return Math.max(0, listBottom - listTop);
    }

    private int contentHeight() {
        return rows.size() * ROW_HEIGHT;
    }

    private int rowY(int index) {
        return listTop + index * ROW_HEIGHT - (int) Math.round(scroll);
    }

    /** Place row controls for the current scroll; hide off-list rows. */
    private void positionRows() {
        for (int i = 0; i < rows.size(); i++) {
            AbstractWidget widget = rows.get(i).widget();
            int y = rowY(i) + (ROW_HEIGHT - CONTROL_HEIGHT) / 2;
            widget.setY(y);
            boolean inList = y + CONTROL_HEIGHT > listTop && y < listBottom;
            widget.visible = inList;
            widget.active = inList;
        }
    }

    private boolean overList(double mouseX, double mouseY) {
        return mouseX >= panelX && mouseX < panelX + panelWidth
                && mouseY >= listTop && mouseY < listBottom;
    }

    private boolean overScrollbar(double mouseX, double mouseY) {
        return contentHeight() > listHeight()
                && mouseX >= panelX + panelWidth - 10
                && mouseX < panelX + panelWidth - 2
                && mouseY >= listTop && mouseY < listBottom;
    }

    private void scrollToMouse(double mouseY) {
        double max = SettingsLogic.maxScroll(contentHeight(), listHeight());
        if (max <= 0 || listHeight() <= 0) return;
        double fraction = (mouseY - listTop) / (double) listHeight();
        targetScroll = SettingsLogic.clampScroll(
                fraction * max, contentHeight(), listHeight());
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
            double scrollX, double scrollY) {
        if (overList(mouseX, mouseY)) {
            targetScroll = SettingsLogic.wheelTarget(
                    targetScroll, scrollY, contentHeight(), listHeight());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            scrollToMouse(mouseY);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button,
            double dragX, double dragY) {
        if (draggingScrollbar) {
            scrollToMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (hasControlDown() && keyCode == InputConstants.KEY_F) {
            setFocused(searchBox);
            searchBox.setFocused(true);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        super.tick();
        // Due slider fields: remove only on a verified save; a failed
        // write stays dirty and is retried after another debounce delay.
        long nowMs = System.currentTimeMillis();
        for (String id : writeDebouncer.dueFields(nowMs,
                ConfigWriteLogic.DEFAULT_DEBOUNCE_MS)) {
            if (VexorConfig.persistField(id)) {
                writeDebouncer.remove(id);
                status = "Saved " + id + " (live, saved).";
            } else {
                writeDebouncer.markFailed(id, nowMs);
                status = "Could not save " + id
                        + " to file — live only, will retry.";
            }
        }
        if (++tickCount % 20 == 0) {
            VexorConfig.retryPendingPersists();
        }
        if (whitelistDirty && SettingsLogic.autosaveDue(true, whitelistEditedMs,
                System.currentTimeMillis(), WHITELIST_AUTOSAVE_DELAY_MS)) {
            flushWhitelist();
        }
        // Keyboard focus (Tab) landing on an off-list row scrolls it into
        // view. Only on a focus change: re-checking every tick would fight
        // mouse-wheel scrolling away from a still-focused row.
        Object focusedNow = getFocused();
        boolean focusChanged = focusedNow != lastFocused;
        lastFocused = focusedNow;
        if (focusChanged && focusedNow instanceof AbstractWidget focused) {
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).widget() != focused) continue;
                int top = i * ROW_HEIGHT;
                if (top < targetScroll) {
                    targetScroll = top;
                } else if (top + ROW_HEIGHT > targetScroll + listHeight()) {
                    targetScroll = top + ROW_HEIGHT - listHeight();
                }
                targetScroll = SettingsLogic.clampScroll(
                        targetScroll, contentHeight(), listHeight());
            }
        }
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.currentTimeMillis();
        scroll = SettingsLogic.smoothScroll(scroll, targetScroll, now - lastFrameMs);
        lastFrameMs = now;
        positionRows();

        renderBackground(graphics, mouseX, mouseY, partialTick);

        // Panel + edge.
        graphics.fill(panelX, panelY, panelX + panelWidth, panelBottom, PANEL_FILL);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + 1, PANEL_EDGE);
        graphics.fill(panelX, panelBottom - 1, panelX + panelWidth, panelBottom, PANEL_EDGE);
        graphics.fill(panelX, panelY, panelX + 1, panelBottom, PANEL_EDGE);
        graphics.fill(panelX + panelWidth - 1, panelY, panelX + panelWidth, panelBottom,
                PANEL_EDGE);

        // Header.
        graphics.drawString(this.font, "VEXOR Settings", panelX + 12, panelY + 10,
                TEXT_MAIN, true);
        String sessionNote = "live - per-setting save";
        graphics.drawString(this.font, sessionNote,
                panelX + panelWidth - 12 - this.font.width(sessionNote), panelY + 10,
                ACCENT, false);

        super.render(graphics, mouseX, mouseY, partialTick);

        // Accent line under the selected tab (not while searching).
        if (query.isBlank() && !tabButtons.isEmpty()) {
            Button selected = tabButtons.get(selectedTab.ordinal());
            graphics.fill(selected.getX(), selected.getY() + selected.getHeight(),
                    selected.getX() + selected.getWidth(),
                    selected.getY() + selected.getHeight() + 2, ACCENT);
        }

        renderRows(graphics, mouseX, mouseY, partialTick);
        renderScrollbar(graphics);
        renderFooter(graphics);
    }

    private void renderRows(GuiGraphics graphics, int mouseX, int mouseY,
            float partialTick) {
        if (listHeight() <= 0) return; // window too short for a list
        int labelX = panelX + 12;
        int labelWidth = Math.max(0, panelWidth - 24 - controlWidth - 16);
        OptionDef hovered = null;

        graphics.enableScissor(panelX + 1, listTop, panelX + panelWidth - 1, listBottom);
        if (selectedTab == Tab.ADAPTIVE && query.isBlank()) {
            int lineY = listTop + 92;
            for (String line : adaptiveLines) {
                if (lineY + 10 > listBottom) break;
                graphics.drawString(this.font,
                        this.font.plainSubstrByWidth(line, panelWidth - 24),
                        panelX + 12, lineY, TEXT_MAIN, false);
                lineY += 12;
            }
        } else if (rows.isEmpty()) {
            graphics.drawCenteredString(this.font, "No settings match \"" + query + "\"",
                    panelX + panelWidth / 2, listTop + 16, TEXT_DIM);
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = rowY(i);
            if (y + ROW_HEIGHT <= listTop || y >= listBottom) continue;
            OptionDef def = row.def();

            boolean blocked = !def.gateModule().isEmpty()
                    && !VexorConfig.moduleAllowed(def.gateModule());
            String label = def.label()
                    + (query.isBlank() ? "" : "  [" + def.tab().label() + "]")
                    + (SettingsLogic.isChanged(values, def) ? " *" : "");
            graphics.drawString(this.font,
                    this.font.plainSubstrByWidth(label, labelWidth),
                    labelX, y + 5, blocked ? BLOCKED : TEXT_MAIN, false);
            String help = blocked
                    ? "Blocked (" + VexorConfig.moduleGateReason(def.gateModule())
                            + ") - value kept for later."
                    : def.help();
            graphics.drawString(this.font,
                    this.font.plainSubstrByWidth(help, labelWidth),
                    labelX, y + 17, TEXT_DIM, false);
            graphics.fill(labelX, y + ROW_HEIGHT - 1,
                    panelX + panelWidth - 12, y + ROW_HEIGHT, ROW_DIVIDER);

            row.widget().render(graphics, mouseX, mouseY, partialTick);

            if (mouseX >= labelX && mouseX < labelX + labelWidth
                    && mouseY >= y && mouseY < y + ROW_HEIGHT
                    && mouseY >= listTop && mouseY < listBottom) {
                hovered = def;
            }
        }
        graphics.disableScissor();

        if (hovered != null) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal(hovered.label()));
            tooltip.add(Component.literal(hovered.help()));
            tooltip.add(Component.literal("Default: "
                    + SettingsLogic.formatDefault(hovered)
                    + (hovered.scope() == SettingsLogic.Scope.COMMON
                            ? "  (common config - server wins)" : "")));
            graphics.renderTooltip(this.font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }

    private void renderScrollbar(GuiGraphics graphics) {
        double max = SettingsLogic.maxScroll(contentHeight(), listHeight());
        if (max <= 0) return;
        int trackX = panelX + panelWidth - 8;
        int trackHeight = listHeight();
        int thumbHeight = Math.max(16,
                (int) (trackHeight * (listHeight() / (double) contentHeight())));
        int thumbY = listTop + (int) ((trackHeight - thumbHeight) * (scroll / max));
        graphics.fill(trackX, listTop, trackX + 4, listBottom, ROW_DIVIDER);
        graphics.fill(trackX, thumbY, trackX + 4, thumbY + thumbHeight,
                draggingScrollbar ? ACCENT : TEXT_DIM);
    }

    private void renderFooter(GuiGraphics graphics) {
        int changed = SettingsLogic.changedCount(values);
        String text = status + "  (" + changed + " changed from default"
                + (changed == 1 ? "" : "s") + "; * marks them.)";
        int maxWidth = Math.max(0, panelWidth - 24 - 178);
        graphics.drawString(this.font,
                this.font.plainSubstrByWidth(text, maxWidth),
                panelX + 12, panelBottom - 24, TEXT_DIM, false);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /** Game keeps running so visual changes are visible as they are made. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        AdaptiveEngine.cancelStaged(); // staged diff dies with the screen
        flushWhitelist();
        flushPendingWrites();
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public void removed() {
        AdaptiveEngine.cancelStaged();
        flushWhitelist();
        flushPendingWrites();
        super.removed();
    }
}
