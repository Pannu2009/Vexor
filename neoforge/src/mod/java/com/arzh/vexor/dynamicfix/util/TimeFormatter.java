package com.arzh.vexor.dynamicfix.util;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Renders a nanosecond duration in the largest unit it reaches, at 4 significant digits. */
public final class TimeFormatter {
    private TimeFormatter() {
    }

    static String formatCompact4Digits(double value) {
        return String.format(Locale.ROOT, "%.4g", value);
    }

    public static String formatNanos(long nanos) {
        TimeUnit unit = largestUnitReached(nanos);
        double scaled = (double) nanos / TimeUnit.NANOSECONDS.convert(1, unit);
        return formatCompact4Digits(scaled) + " " + suffix(unit);
    }

    private static TimeUnit largestUnitReached(long nanos) {
        for (TimeUnit unit : new TimeUnit[]{TimeUnit.DAYS, TimeUnit.HOURS, TimeUnit.MINUTES,
                TimeUnit.SECONDS, TimeUnit.MILLISECONDS, TimeUnit.MICROSECONDS}) {
            if (unit.convert(nanos, TimeUnit.NANOSECONDS) > 0) {
                return unit;
            }
        }
        return TimeUnit.NANOSECONDS;
    }

    private static String suffix(TimeUnit unit) {
        return switch (unit) {
            case NANOSECONDS -> "ns";
            case MICROSECONDS -> "\u03bcs";
            case MILLISECONDS -> "ms";
            case SECONDS -> "s";
            case MINUTES -> "min";
            case HOURS -> "h";
            case DAYS -> "d";
        };
    }
}
