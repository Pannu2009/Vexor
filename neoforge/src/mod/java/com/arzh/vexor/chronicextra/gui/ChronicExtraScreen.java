package com.arzh.vexor.chronicextra.gui;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** ChronicExtra settings screen. Own code, vanilla widgets only. */
public final class ChronicExtraScreen extends Screen {
    private final Screen parent;
    private final ChronicExtraOptions opt = ChronicExtraOptions.get();
    public ChronicExtraScreen(Screen parent) {
        super(Component.literal("Vexor — ChronicExtra"));
        this.parent = parent;
    }
    public static Screen create(Screen parent) { return new ChronicExtraScreen(parent); }

    @Override protected void init() {
        int w = 220, x = (width - w) / 2, y = 40;
        y = add(x, y, w, "ChronicX renderer: " + opt.chronicx.mode, b -> {
            opt.chronicx.mode = switch (opt.chronicx.mode) {
                case "suppress" -> "observe"; case "observe" -> "off"; default -> "suppress"; };
            save(); rebuildWidgets();
        });
        y = add(x, y, w, "ChronicX workers: " + (opt.chronicx.workerThreads == 0 ? "Auto" : opt.chronicx.workerThreads), b -> {
            opt.chronicx.workerThreads = (opt.chronicx.workerThreads + 1) % 5; save(); rebuildWidgets();
        });
        y = add(x, y, w, "Chunk upload budget: " + opt.chronicx.uploadBudgetMs + " ms/frame", b -> {
            opt.chronicx.uploadBudgetMs = opt.chronicx.uploadBudgetMs >= 8 ? 1 : opt.chronicx.uploadBudgetMs * 2;
            save(); rebuildWidgets();
        });
        y = add(x, y, w, "Render distance: " + minecraft.options.renderDistance().get() + " chunks", b -> {
            int v = minecraft.options.renderDistance().get();
            minecraft.options.renderDistance().set(v >= 16 ? 4 : v + 2);
            minecraft.options.save(); rebuildWidgets();
        });
        y = add(x, y, w, "Particles: " + minecraft.options.particles().get(), b -> {
            ParticleStatus[] v = ParticleStatus.values();
            minecraft.options.particles().set(v[(minecraft.options.particles().get().ordinal() + 1) % v.length]);
            minecraft.options.save(); rebuildWidgets();
        });
        y = add(x, y, w, "Clouds: " + minecraft.options.cloudStatus().get(), b -> {
            CloudStatus[] v = CloudStatus.values();
            minecraft.options.cloudStatus().set(v[(minecraft.options.cloudStatus().get().ordinal() + 1) % v.length]);
            minecraft.options.save(); rebuildWidgets();
        });
        y = add(x, y, w, "Entity/block-entity distance: " + (opt.performance.entityRenderDistance == 0 ? "No limit" : opt.performance.entityRenderDistance + " blocks"), b -> {
            int v = opt.performance.entityRenderDistance;
            opt.performance.entityRenderDistance = v >= 128 ? 0 : v + 16; save(); rebuildWidgets();
        });
        y = add(x, y, w, "Weather render: " + onOff(opt.extra.weatherRender), b -> {
            opt.extra.weatherRender = !opt.extra.weatherRender; save(); rebuildWidgets(); });
        y = add(x, y, w, "Hide toasts: " + onOff(opt.extra.hideToasts), b -> {
            opt.extra.hideToasts = !opt.extra.hideToasts; save(); rebuildWidgets(); });
        y = add(x, y, w, "Disable spawn chunks: " + onOff(opt.performance.disableSpawnChunks), b -> {
            opt.performance.disableSpawnChunks = !opt.performance.disableSpawnChunks; save(); rebuildWidgets(); });
        y = add(x, y, w, "FPS overlay: " + onOff(opt.overlay.enabled), b -> {
            opt.overlay.enabled = !opt.overlay.enabled; save(); rebuildWidgets(); });
        addRenderableWidget(Button.builder(Component.literal("Vanilla video settings"),
                b -> minecraft.setScreen(new VideoSettingsScreen(this, minecraft, minecraft.options)))
                .bounds(x, y + 4, w, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(x, height - 28, w, 20).build());
    }
    private int add(int x, int y, int w, String label, Button.OnPress press) {
        addRenderableWidget(Button.builder(Component.literal(label), press).bounds(x, y, w, 20).build());
        return y + 24;
    }
    private static String onOff(boolean v) { return v ? "ON" : "OFF"; }
    private void save() { opt.save(); }
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, 16, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal("ChronicX mode/workers apply after restart"),
                width / 2, 28, 0xAAAAAA);
    }
    @Override public void onClose() { save(); minecraft.setScreen(parent); }
}
