package com.arzh.vexor.client.render.extras;

/** Weather render density factor by level: FULL 1.0, HALF 0.5, QUARTER 0.25. */
public final class WeatherDensityPolicy {
    private WeatherDensityPolicy() { }
    public static double factor(ClientExtrasSettings settings) {
        if (!settings.extrasEnabled) return 1.0;
        return switch (settings.weatherDensityLevel) {
            case 1 -> 0.5;
            case 2 -> 0.25;
            default -> 1.0;
        };
    }
    /** Scaled particle count for a vanilla count; never negative. */
    public static int scaledCount(ClientExtrasSettings settings, int vanillaCount) {
        if (vanillaCount <= 0) return 0;
        return (int) Math.round(vanillaCount * factor(settings));
    }
}
