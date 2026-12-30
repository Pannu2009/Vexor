package com.arzh.vexor.dynamicfix.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Explains one config option, using its translation entry as the body text.
 */
public class DynamicFixOptionInfoScreen extends Screen {
    private final Screen parentScreen;
    private final Component bodyText;

    public DynamicFixOptionInfoScreen(Screen lastScreen, String optionName) {
        super(Component.literal(optionName));
        this.parentScreen = lastScreen;
        this.bodyText = Component.translatable("vexor.fixes.option." + optionName);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .pos(this.width / 2 - 100, this.height - 29)
                .size(200, 20)
                .build());
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parentScreen);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);
        Font font = this.minecraft.font;
        int lineY = 50;
        for (FormattedCharSequence line : font.split(this.bodyText, this.width - 50)) {
            graphics.drawString(font, line, 10, lineY, 0xFFFFFF, true);
            lineY += font.lineHeight;
        }
    }
}
