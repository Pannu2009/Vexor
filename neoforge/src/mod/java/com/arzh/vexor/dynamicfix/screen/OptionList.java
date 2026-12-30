package com.arzh.vexor.dynamicfix.screen;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.core.config.Option;
import com.arzh.vexor.dynamicfix.core.config.OptionCategories;
import com.arzh.vexor.dynamicfix.core.config.OptionType;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Scrollable config list: one heading per category, then its boolean options
 * as toggle rows with a help button. Child options follow their parent,
 * indented by depth.
 */
public class OptionList extends ContainerObjectSelectionList<OptionList.Entry> {

    private static final int DEPTH_OFFSET = 20;

    private static final Component OPTION_ON = Component.translatable("vexor.fixes.option.on")
            .withStyle(style -> style.withColor(ChatFormatting.GREEN));
    private static final Component OPTION_OFF = Component.translatable("vexor.fixes.option.off")
            .withStyle(style -> style.withColor(ChatFormatting.RED));

    /** Options already reported as missing help text in a dev environment. */
    private static final Set<String> OPTIONS_MISSING_HELP = new HashSet<>();

    private final DynamicFixConfigScreen mainScreen;
    private final Set<Option<?>> listedOptions = new HashSet<>();
    private int widestName;

    public OptionList(DynamicFixConfigScreen screen, Minecraft client) {
        super(client, screen.width + 45, screen.height - 52, 20, 20);
        this.mainScreen = screen;

        Multimap<String, Option<?>> byCategory =
                DynamicFixMixinPlugin.instance.config.getOptionCategoryMap();
        for (String category : OptionCategories.getCategoriesInOrder()) {
            String headingKey = "vexor.fixes.option.category." + category;
            addEntry(new CategoryEntry(Component.translatable(headingKey).withStyle(Style.EMPTY
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable(headingKey + ".description"))))));
            List<Option<?>> topLevel = new ArrayList<>();
            for (Option<?> option : byCategory.get(category)) {
                if (dotCount(option.getName()) >= 2) {
                    topLevel.add(option);
                }
            }
            topLevel.sort(Comparator.comparing(Option::getName));
            topLevel.forEach(this::addOptionTree);
        }
    }

    private static int dotCount(String name) {
        int dots = 0;
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) == '.') {
                dots++;
            }
        }
        return dots;
    }

    private static MutableComponent labelFor(Option<?> option) {
        String friendlyKey = "vexor.fixes.option.name." + option.getName();
        MutableComponent rawName = Component.literal(option.getSelfName());
        if (!I18n.exists(friendlyKey)) {
            return rawName;
        }
        return Component.translatable(friendlyKey).withStyle(style ->
                style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, rawName)));
    }

    /** Adds the option (once) followed by its children in name order. */
    private void addOptionTree(Option<?> option) {
        // Only boolean options get a toggle row for now.
        if (option.getType() != OptionType.BOOLEAN || !this.listedOptions.add(option)) {
            return;
        }
        int labelWidth = this.minecraft.font.width(labelFor(option)) + DEPTH_OFFSET * option.getDepth();
        this.widestName = Math.max(labelWidth, this.widestName);
        addEntry(new OptionEntry(option.getName(), option));

        List<Option<?>> children = new ArrayList<>();
        for (Option<?> candidate : DynamicFixMixinPlugin.instance.config.getOptionMap().values()) {
            if (candidate.getParent() == option) {
                children.add(candidate);
            }
        }
        children.sort(Comparator.comparing(Option::getName));
        children.forEach(this::addOptionTree);
    }

    public void updateOptionEntryStatuses() {
        for (Entry entry : children()) {
            if (entry instanceof OptionEntry optionEntry) {
                optionEntry.updateStatus();
            }
        }
    }

    @Override
    protected int getScrollbarPosition() {
        return super.getScrollbarPosition() + 35;
    }

    @Override
    public int getRowWidth() {
        return super.getRowWidth() + 32;
    }

    class CategoryEntry extends Entry {
        private final Component heading;
        private final int headingWidth;

        CategoryEntry(Component heading) {
            this.heading = heading;
            this.headingWidth = OptionList.this.minecraft.font.width(heading);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                           int mouseX, int mouseY, boolean hovering, float partialTick) {
            int x = OptionList.this.minecraft.screen.width / 2 - this.headingWidth / 2;
            graphics.drawString(OptionList.this.minecraft.font, this.heading, x, top + height - 10, 16777215);
        }

        @Override
        public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            return null;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return Collections.emptyList();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return Collections.emptyList();
        }
    }

    class OptionEntry extends Entry {
        private final Option<Boolean> option;
        private final Button toggleButton;
        private final Button helpButton;

        OptionEntry(String optionName, Option<?> option) {
            this.option = option.asBoolean();
            this.toggleButton = buildToggleButton();
            updateStatus();
            this.helpButton = new Button.Builder(Component.literal("?"), button -> {
                OptionList.this.mainScreen.setLastScrollAmount(getScrollAmount());
                Minecraft.getInstance().setScreen(
                        new DynamicFixOptionInfoScreen(OptionList.this.mainScreen, optionName));
            }).pos(75, 0).size(20, 20).build();
            if (!I18n.exists("vexor.fixes.option." + optionName)) {
                this.helpButton.active = false;
                if (DynamicFixPlatformHooks.INSTANCE.isDevEnv() && OPTIONS_MISSING_HELP.add(optionName)) {
                    DynamicFix.LOGGER.warn("Missing help for {}", optionName);
                }
            }
        }

        private Button buildToggleButton() {
            Tooltip tooltip = null;
            if (this.option.isModDefined()) {
                String stateKey = "vexor.fixes.option." + (this.option.getValue() ? "enabled" : "disabled");
                tooltip = Tooltip.create(Component.translatable(stateKey).append(
                        Component.translatable("vexor.fixes.option.mod_override",
                                String.join(", ", this.option.getDefiningMods()))));
            }
            return new Button.Builder(Component.literal(""), button -> flipAndSave())
                    .tooltip(tooltip).pos(0, 0).size(55, 20).build();
        }

        private void flipAndSave() {
            flip();
            try {
                DynamicFixMixinPlugin.instance.config.save();
                OptionList.this.mainScreen.madeChanges = true;
            } catch (IOException failure) {
                flip();
                DynamicFix.LOGGER.error("Unable to save config", failure);
            }
            OptionList.this.updateOptionEntryStatuses();
        }

        private void flip() {
            this.option.setValue(!this.option.getValue(), !this.option.isUserDefined());
        }

        void updateStatus() {
            this.toggleButton.active =
                    !(this.option.isModDefined() || this.option.isEffectivelyDisabledByParent());
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                           int mouseX, int mouseY, boolean hovering, float partialTick) {
            MutableComponent label = labelFor(this.option);
            if (this.option.isUserDefined()) {
                label = label.withStyle(style -> style.withItalic(true))
                        .append(Component.translatable("vexor.fixes.config.not_default"));
            }
            int textX = left + DEPTH_OFFSET * this.option.getDepth() + 160 - OptionList.this.widestName;
            int textY = top + height / 2 - 4;
            graphics.drawString(OptionList.this.minecraft.font, label, textX, textY, 16777215);

            this.toggleButton.setPosition(left + 175, top);
            this.toggleButton.setMessage(this.option.getValue() ? OPTION_ON : OPTION_OFF);
            this.toggleButton.render(graphics, mouseX, mouseY, partialTick);
            this.helpButton.setPosition(left + 230, top);
            this.helpButton.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return ImmutableList.of(this.toggleButton, this.helpButton);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            for (GuiEventListener listener : children()) {
                if (listener.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            for (GuiEventListener listener : children()) {
                if (listener.mouseReleased(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return Collections.emptyList();
        }
    }

    public abstract static class Entry extends ContainerObjectSelectionList.Entry<Entry> {
    }
}
