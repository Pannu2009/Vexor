package com.arzh.vexor.client.render.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/**
 * One option row: label on the left, control on the right.
 *
 * <p>Controls are drawn with plain fills (no textures): a pill for toggles,
 * a track with a knob for stepped values, and a cycler box for choices.
 * Left-click activates; right-click on a choice steps backwards. Stepped
 * rows set their value from the click position on the track.
 */
public final class OptionRow {

    static final int ROW_HEIGHT = 26;
    private static final int CONTROL_WIDTH = 110;
    private static final int CONTROL_HEIGHT = 18;
    private static final int LABEL_INSET = 6;

    private static final int ROW_BG = 0x80181820;
    private static final int ROW_BG_HOVER = 0xA024242E;
    private static final int CONTROL_BG = 0xFF26262E;
    private static final int ACCENT = 0xFF3FA37C;
    private static final int ACCENT_DIM = 0xFF55555F;
    private static final int TEXT = 0xFFF2F2F2;

    private final OptionCatalog.Option option;
    private final SettingsAccess settings;
    private int x;
    private int y;
    private int width;

    public OptionRow(OptionCatalog.Option option, SettingsAccess settings) {
        this.option = option;
        this.settings = settings;
    }

    public OptionCatalog.Option option() {
        return option;
    }

    public void place(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    private int controlX() {
        return x + width - CONTROL_WIDTH - LABEL_INSET;
    }

    private int controlY() {
        return y + (ROW_HEIGHT - CONTROL_HEIGHT) / 2;
    }

    /** Handles a click; returns true if the value changed. */
    public boolean click(double mouseX, double mouseY, int button) {
        if (mouseX < controlX() || mouseX >= controlX() + CONTROL_WIDTH
                || mouseY < controlY() || mouseY >= controlY() + CONTROL_HEIGHT) {
            return false;
        }
        switch (option.kind()) {
            case TOGGLE -> {
                if (button != 0) {
                    return false;
                }
                settings.setToggle(option.id(), !settings.getToggle(option.id()));
                return true;
            }
            case CHOICE -> {
                if (button != 0 && button != 1) {
                    return false;
                }
                int count = option.choices().size();
                int delta = button == 1 ? -1 : 1;
                int next = Math.floorMod(settings.getChoice(option.id()) + delta, count);
                settings.setChoice(option.id(), next);
                return true;
            }
            case STEPPED -> {
                if (button != 0) {
                    return false;
                }
                // Fraction over the drawn track (inset 4px each side,
                // knob 4px wide), not the whole control box, so the
                // click lands on the value under the cursor.
                double fraction = (mouseX - controlX() - 4)
                        / (CONTROL_WIDTH - 12.0);
                fraction = Math.max(0.0, Math.min(1.0, fraction));
                int raw = option.min() + (int) Math.round(fraction * (option.max() - option.min()));
                settings.setStepped(option.id(), raw); // draft snaps to step grid
                return true;
            }
        }
        return false;
    }

    public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + ROW_HEIGHT;
        graphics.fill(x, y, x + width, y + ROW_HEIGHT, hovered ? ROW_BG_HOVER : ROW_BG);
        int labelY = y + (ROW_HEIGHT - font.lineHeight) / 2;
        graphics.drawString(font, I18n.get(option.labelKey()), x + LABEL_INSET, labelY, TEXT, false);

        int cx = controlX();
        int cy = controlY();
        graphics.fill(cx, cy, cx + CONTROL_WIDTH, cy + CONTROL_HEIGHT, CONTROL_BG);
        switch (option.kind()) {
            case TOGGLE -> renderToggle(graphics, font, cx, cy);
            case CHOICE -> renderChoice(graphics, font, cx, cy);
            case STEPPED -> renderStepped(graphics, font, cx, cy);
        }
    }

    private void renderToggle(GuiGraphics graphics, Font font, int cx, int cy) {
        boolean on = settings.getToggle(option.id());
        int pillWidth = 34;
        int pillX = cx + CONTROL_WIDTH - pillWidth - 4;
        int pillY = cy + 3;
        graphics.fill(pillX, pillY, pillX + pillWidth, pillY + CONTROL_HEIGHT - 6,
                on ? ACCENT : ACCENT_DIM);
        int knob = CONTROL_HEIGHT - 8;
        int knobX = on ? pillX + pillWidth - knob - 1 : pillX + 1;
        graphics.fill(knobX, pillY + 1, knobX + knob, pillY + 1 + knob, TEXT);
        String word = I18n.get(on ? "vexor.screen.state.on" : "vexor.screen.state.off");
        graphics.drawString(font, word, cx + 6, cy + (CONTROL_HEIGHT - font.lineHeight) / 2, TEXT, false);
    }

    private void renderChoice(GuiGraphics graphics, Font font, int cx, int cy) {
        String word = I18n.get(option.choices().get(settings.getChoice(option.id())));
        int textX = cx + (CONTROL_WIDTH - font.width(word)) / 2;
        graphics.drawString(font, word, textX, cy + (CONTROL_HEIGHT - font.lineHeight) / 2, TEXT, false);
        // Cycler arrows as text glyphs; no texture assets needed.
        graphics.drawString(font, "<", cx + 4, cy + (CONTROL_HEIGHT - font.lineHeight) / 2, TEXT, false);
        graphics.drawString(font, ">", cx + CONTROL_WIDTH - 4 - font.width(">"),
                cy + (CONTROL_HEIGHT - font.lineHeight) / 2, TEXT, false);
    }

    private void renderStepped(GuiGraphics graphics, Font font, int cx, int cy) {
        int value = settings.getStepped(option.id());
        double fraction = option.max() == option.min() ? 0.0
                : (value - option.min()) / (double) (option.max() - option.min());
        int trackY = cy + CONTROL_HEIGHT / 2 - 1;
        graphics.fill(cx + 4, trackY, cx + CONTROL_WIDTH - 4, trackY + 2, ACCENT_DIM);
        int knobX = cx + 4 + (int) Math.round(fraction * (CONTROL_WIDTH - 12));
        graphics.fill(knobX, cy + 3, knobX + 4, cy + CONTROL_HEIGHT - 3, ACCENT);
        String word = valueText(value);
        int textX = cx + (CONTROL_WIDTH - font.width(word)) / 2;
        graphics.drawString(font, word, textX, cy + (CONTROL_HEIGHT - font.lineHeight) / 2, TEXT, false);
    }

    /** Display text for stepped values; 0 has special meanings per option. */
    private String valueText(int value) {
        if (value == 0 && option.id().equals("frame_cap")) {
            return I18n.get("vexor.screen.value.uncapped");
        }
        if (value == 0 && (option.id().equals("bake_workers") || option.id().equals("gui_scale"))) {
            return I18n.get("vexor.screen.value.auto");
        }
        return Integer.toString(value);
    }
}
