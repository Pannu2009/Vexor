package com.arzh.vexor.client.render.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.List;

/**
 * Left-hand category sidebar for the settings screen.
 *
 * <p>Plain component with its own geometry and hit-testing; the screen owns
 * placement and forwards clicks. Row height is font height (9px) plus 13px
 * of breathing room, giving a 22px click target — comfortably above the
 * ~20px vanilla button height without wasting vertical space.
 */
public final class CategoryRail {

    static final int ROW_HEIGHT = 22;
    static final int TEXT_INSET = 8;

    // Palette chosen for legibility on a dimmed world background: near-black
    // panel, warm accent for the selected row. ARGB.
    private static final int PANEL = 0xB0141418;
    private static final int ROW_HOVER = 0x40FFFFFF;
    private static final int ROW_SELECTED = 0xE02E5E4E;
    private static final int TEXT = 0xFFF2F2F2;
    private static final int TEXT_DIM = 0xFFB8B8C0;

    private final List<OptionCatalog.Category> categories;
    private int selectedIndex;
    private int x;
    private int y;
    private int width;

    public CategoryRail(List<OptionCatalog.Category> categories) {
        this.categories = List.copyOf(categories);
    }

    public void place(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    public int height() {
        return categories.size() * ROW_HEIGHT;
    }

    public OptionCatalog.Category selected() {
        return categories.get(selectedIndex);
    }

    public void select(int index) {
        if (index >= 0 && index < categories.size()) {
            selectedIndex = index;
        }
    }

    /** Returns true if the click landed on a category (and selected it). */
    public boolean click(double mouseX, double mouseY) {
        if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height()) {
            return false;
        }
        int index = (int) ((mouseY - y) / ROW_HEIGHT);
        if (index != selectedIndex) {
            selectedIndex = index;
            return true;
        }
        return false;
    }

    public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + height(), PANEL);
        for (int i = 0; i < categories.size(); i++) {
            int rowY = y + i * ROW_HEIGHT;
            boolean hovered = mouseX >= x && mouseX < x + width
                    && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
            if (i == selectedIndex) {
                graphics.fill(x, rowY, x + width, rowY + ROW_HEIGHT, ROW_SELECTED);
            } else if (hovered) {
                graphics.fill(x, rowY, x + width, rowY + ROW_HEIGHT, ROW_HOVER);
            }
            int textY = rowY + (ROW_HEIGHT - font.lineHeight) / 2;
            graphics.drawString(font, I18n.get(categories.get(i).labelKey()),
                    x + TEXT_INSET, textY, i == selectedIndex ? TEXT : TEXT_DIM, false);
        }
    }
}
