package com.arzh.vexor.dynamicfix.screen;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Options screen: a scrollable list of toggles (position remembered across
 * visits), a wiki link, and a done button that turns into a restart prompt
 * once anything has been changed.
 */
public class DynamicFixConfigScreen extends Screen {
    private static final String WIKI_URL =
            "https://github.com/Pannu2009/Vexor/wiki/Summary-of-Patches";
    private static final int BUTTON_WIDTH = 150;
    private static final int BUTTON_HEIGHT = 20;

    private final Screen previousScreen;
    private OptionList optionList;
    private Button doneButton;
    private double savedScrollAmount;

    public boolean madeChanges = false;

    public DynamicFixConfigScreen(Screen previousScreen) {
        super(Component.translatable("vexor.fixes.config"));
        this.previousScreen = previousScreen;
    }

    @Override
    protected void init() {
        optionList = new OptionList(this, minecraft);
        optionList.setScrollAmount(savedScrollAmount);
        addWidget(optionList);

        int buttonY = height - 29;
        int leftX = width / 2 - 155;
        addRenderableWidget(new Button.Builder(
                Component.translatable("vexor.fixes.config.wiki"),
                button -> Util.getPlatform().openUri(WIKI_URL))
                .pos(leftX, buttonY)
                .size(BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());
        doneButton = new Button.Builder(CommonComponents.GUI_DONE, button -> onClose())
                .pos(leftX + 160, buttonY)
                .size(BUTTON_WIDTH, BUTTON_HEIGHT)
                .build();
        addRenderableWidget(doneButton);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(previousScreen);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        optionList.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        doneButton.setMessage(madeChanges
                ? Component.translatable("vexor.fixes.config.done_restart")
                : CommonComponents.GUI_DONE);
    }

    public void setLastScrollAmount(double amount) {
        this.savedScrollAmount = amount;
    }
}
