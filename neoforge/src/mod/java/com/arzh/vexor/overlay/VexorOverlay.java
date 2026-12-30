package com.arzh.vexor.overlay;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.sun.management.OperatingSystemMXBean;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;


public final class VexorOverlay {

    private static final OverlayStats STATS = new OverlayStats();
    private static final OperatingSystemMXBean OS =
            ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
    private static final ChronicExtraOptions.OverlaySettings DEFAULTS =
            new ChronicExtraOptions.OverlaySettings();

    private static int tickCounter;
    private static int levelTicks;
    private static int cpuPercent = -1;
    private static double cpuSmoothed = -1.0D;
    private static long lastProcessCpuNs = -1L;
    private static long lastSampleNs = -1L;
    private static long memUsedMb;
    private static long memMaxMb;
    // Smooth fade state: alpha eases toward 1 when enabled, 0 when off.
    private static float fadeAlpha;
    private static long fadeLastMs;
    private static String lastSettingsKey = "";

    private VexorOverlay() {
    }

    /** Live settings, or defaults if the config is not loaded yet / was hand-edited to null. */
    static ChronicExtraOptions.OverlaySettings settings() {
        try {
            ChronicExtraOptions.OverlaySettings overlay = ChronicExtraOptions.get().overlay;
            return overlay != null ? overlay : DEFAULTS;
        } catch (IllegalStateException e) {
            return DEFAULTS;
        }
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath("vexor", "overlay"),
                VexorOverlay::render);
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            STATS.reset();
            tickCounter = 0;
            levelTicks = 0;
            cpuPercent = -1;
            cpuSmoothed = -1.0D;
            lastProcessCpuNs = -1L;
            lastSampleNs = -1L;
            return;
        }
        levelTicks++;
        if (++tickCounter < 20) {
            return;
        }
        tickCounter = 0;
        // Skip the first ~3 seconds in a world: terrain loading FPS is
        // not gameplay and would drag avg/min down.
        if (levelTicks > 60) {
            STATS.sample(mc.getFps());
        }
        ChronicExtraOptions.OverlaySettings settings = settings();
        if (settings.showCpu) {
            sampleCpu();
        }
        if (settings.showMemory) {
            Runtime rt = Runtime.getRuntime();
            memUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            memMaxMb = rt.maxMemory() / (1024L * 1024L);
        }
    }

    private static void sampleCpu() {
        if (OS == null) {
            return;
        }
        long nowNs = System.nanoTime();
        long processCpuNs = OS.getProcessCpuTime();
        if (processCpuNs < 0L) {
            return;
        }
        if (lastProcessCpuNs >= 0L && lastSampleNs >= 0L
                && processCpuNs >= lastProcessCpuNs && nowNs > lastSampleNs) {
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
            double pct = (processCpuNs - lastProcessCpuNs) * 100.0D
                    / ((nowNs - lastSampleNs) * (double) cores);
            pct = Math.max(0.0D, Math.min(100.0D, pct));
            cpuSmoothed = cpuSmoothed < 0.0D ? pct : cpuSmoothed * 0.5D + pct * 0.5D;
            cpuPercent = (int) Math.round(cpuSmoothed);
        }
        lastProcessCpuNs = processCpuNs;
        lastSampleNs = nowNs;
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        ChronicExtraOptions.OverlaySettings settings = settings();
        float alpha = updateFade(settings);
        if (alpha <= 0.01F) {
            return;
        }

        int fpsNow = STATS.sampleCount() > 0 ? STATS.current() : mc.getFps();
        List<String> lines = new ArrayList<>(2);
        lines.add("FPS " + fpsNow + "  avg " + STATS.average()
                + "  min " + STATS.minimum());
        if (settings.showCpu || settings.showMemory) {
            StringBuilder second = new StringBuilder();
            if (settings.showCpu) {
                second.append("CPU ").append(cpuPercent < 0 ? "--" : cpuPercent + "%");
            }
            if (settings.showMemory) {
                if (!second.isEmpty()) {
                    second.append("  ");
                }
                second.append("MEM ").append(memUsedMb).append('/').append(memMaxMb).append(" MB");
            }
            lines.add(second.toString());
        }

        int width = 0;
        for (String line : lines) {
            width = Math.max(width, mc.font.width(line));
        }
        int height = lines.size() * 10;

        // Draw at 100% size around the origin, scaled, then translated so
        // the box (text plus 3px padding) lands in the chosen corner with
        // a 3px margin from the screen edge.
        float scale = Math.max(50, Math.min(200, settings.scalePercent)) / 100.0F;
        float boxWidth = (width + 6) * scale;
        float boxHeight = (height + 3) * scale;
        ChronicExtraOptions.OverlaySettings.Corner corner =
                settings.corner != null ? settings.corner : DEFAULTS.corner;
        float boxX = corner.isRight() ? graphics.guiWidth() - boxWidth - 3 : 3;
        float boxY = corner.isBottom() ? graphics.guiHeight() - boxHeight - 3 : 3;

        graphics.pose().pushPose();
        graphics.pose().translate(boxX, boxY, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.fill(0, 0, width + 6, height + 3, (Math.round(alpha * 0x66) << 24));
        int y = 2;
        for (String line : lines) {
            graphics.drawString(mc.font, line, 3, y, (Math.round(alpha * 255.0F) << 24) | 0xFFFFFF, false);
            y += 10;
        }
        graphics.pose().popPose();
    }

    
    private static float updateFade(ChronicExtraOptions.OverlaySettings settings) {
        long now = System.currentTimeMillis();
        long dt = fadeLastMs == 0L ? 16L : Math.min(100L, now - fadeLastMs);
        fadeLastMs = now;
        String key = settings.corner + "|" + settings.scalePercent + "|"
                + settings.showCpu + "|" + settings.showMemory;
        if (!key.equals(lastSettingsKey)) {
            if (!lastSettingsKey.isEmpty() && settings.enabled) {
                fadeAlpha = Math.min(fadeAlpha, 0.35F);
            }
            lastSettingsKey = key;
        }
        float target = settings.enabled ? 1.0F : 0.0F;
        float step = dt / 300.0F;
        if (fadeAlpha < target) {
            fadeAlpha = Math.min(target, fadeAlpha + step);
        } else if (fadeAlpha > target) {
            fadeAlpha = Math.max(target, fadeAlpha - step);
        }
        return fadeAlpha;
    }
}
