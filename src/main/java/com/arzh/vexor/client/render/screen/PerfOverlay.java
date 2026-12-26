package com.arzh.vexor.client.render.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/**
 * Top-right performance readout: current/average/min FPS, CPU %, RAM.
 *
 * <p>The box is sized from the widest line each repaint, anchored to the
 * top-right corner with a small margin so it never covers the crosshair
 * area. Callers gate visibility on the {@code perf_overlay} option and call
 * {@link PerfSampler#onFrame()} once per frame.
 */
public final class PerfOverlay {

    private static final int MARGIN = 6;
    private static final int PADDING = 5;
    private static final int LINE_GAP = 2;
    private static final int BOX_BG = 0x900E0E12;
    private static final int TEXT = 0xFFF2F2F2;

    private PerfOverlay() {}

    public static void render(GuiGraphics graphics, Font font, int screenWidth,
                              PerfSampler sampler) {
        PerfSampler.Reading r = sampler.reading();
        String[] lines = {
                String.format(Locale.ROOT, "FPS %s  avg %s  min %s",
                        whole(r.currentFps()), whole(r.averageFps()), whole(r.minFps())),
                "CPU " + (r.cpuPercent() < 0.0 ? "--"
                        : String.format(Locale.ROOT, "%.0f%%", r.cpuPercent())),
                String.format(Locale.ROOT, "RAM %s / %s",
                        mib(r.ramUsedBytes()), mib(r.ramMaxBytes())),
        };

        int textWidth = 0;
        for (String line : lines) {
            textWidth = Math.max(textWidth, font.width(line));
        }
        int boxWidth = textWidth + PADDING * 2;
        int lineHeight = font.lineHeight + LINE_GAP;
        int boxHeight = lines.length * lineHeight - LINE_GAP + PADDING * 2;
        int boxX = screenWidth - MARGIN - boxWidth;
        int boxY = MARGIN;

        graphics.fill(boxX, boxY, boxX + boxWidth, boxY + boxHeight, BOX_BG);
        for (int i = 0; i < lines.length; i++) {
            graphics.drawString(font, lines[i], boxX + PADDING,
                    boxY + PADDING + i * lineHeight, TEXT, false);
        }
    }

    private static String whole(double fps) {
        return Long.toString(Math.round(fps));
    }

    private static String mib(long bytes) {
        // MiB, one decimal below a GiB so small heaps still read precisely.
        double mib = bytes / 1048576.0;
        return mib >= 1024.0
                ? String.format(Locale.ROOT, "%.1f GiB", mib / 1024.0)
                : String.format(Locale.ROOT, "%.0f MiB", mib);
    }
}
