package com.arzh.chronicx.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Text codec for {@link ChronicConfig}: one {@code key=value} per line,
 * {@code #} comments, blank lines ignored.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Implements ChronicX-SPEC.md section 9: a corrupt config falls back to
 * defaults with warnings, never a crash. Clean-room: format and code are
 * original to this module; no third-party config code was consulted.
 *
 * <p>Parsing never throws on bad input. Unknown keys, malformed lines,
 * unparsable values and out-of-range numbers each produce a warning string
 * and leave that setting at its default (or clamped, for numbers).
 * Serialisation is deterministic: fixed key order, one trailing newline.
 */
public final class ConfigCodec {

    private ConfigCodec() { }

    public static final class Result {
        private final ChronicConfig config;
        private final List<String> warnings;

        Result(ChronicConfig config, List<String> warnings) {
            this.config = config;
            this.warnings = Collections.unmodifiableList(new ArrayList<String>(warnings));
        }

        public ChronicConfig config() { return config; }
        public List<String> warnings() { return warnings; }
        public boolean hasWarnings() { return !warnings.isEmpty(); }
    }

    public static String serialize(ChronicConfig c) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ChronicX configuration\n");
        sb.append("# worker_threads: 0 = auto, otherwise 1-")
          .append(ChronicConfig.MAX_WORKER_THREADS).append('\n');
        line(sb, "worker_threads", Integer.toString(c.workerThreads()));
        line(sb, "occlusion_culling", Boolean.toString(c.occlusionCulling()));
        line(sb, "translucent_sorting", c.translucentSorting().name());
        line(sb, "upload_budget_ms", Integer.toString(c.uploadBudgetMs()));
        line(sb, "chunk_update_speed", Integer.toString(c.chunkUpdateSpeed()));
        line(sb, "debug_overlay", Boolean.toString(c.debugOverlay()));
        line(sb, "smooth_lighting", c.smoothLightingMode().name());
        line(sb, "leaves", c.leavesMode().name());
        return sb.toString();
    }

    private static void line(StringBuilder sb, String key, String value) {
        sb.append(key).append('=').append(value).append('\n');
    }

    public static Result parse(String text) {
        List<String> warnings = new ArrayList<String>();
        ChronicConfig.Builder b = ChronicConfig.defaults().toBuilder();
        if (text == null) {
            warnings.add("config text was null; using defaults");
            return new Result(b.build(), warnings);
        }
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i].trim();
            int lineNo = i + 1;
            if (raw.isEmpty() || raw.startsWith("#")) {
                continue;
            }
            int eq = raw.indexOf('=');
            if (eq <= 0) {
                warnings.add("line " + lineNo + ": not key=value, ignored: " + raw);
                continue;
            }
            String key = raw.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = raw.substring(eq + 1).trim();
            apply(b, key, value, lineNo, warnings);
        }
        return new Result(b.build(), warnings);
    }

    private static void apply(ChronicConfig.Builder b, String key, String value,
                              int lineNo, List<String> warnings) {
        if ("worker_threads".equals(key)) {
            Integer v = parseInt(value, key, lineNo, warnings);
            if (v != null) {
                b.workerThreads(clampWarn(v, ChronicConfig.MIN_WORKER_THREADS,
                        ChronicConfig.MAX_WORKER_THREADS, key, lineNo, warnings));
            }
        } else if ("occlusion_culling".equals(key)) {
            Boolean v = parseBool(value, key, lineNo, warnings);
            if (v != null) b.occlusionCulling(v);
        } else if ("translucent_sorting".equals(key)) {
            ChronicConfig.TranslucentSorting v = parseEnum(
                    ChronicConfig.TranslucentSorting.class, value, key, lineNo, warnings);
            if (v != null) b.translucentSorting(v);
        } else if ("upload_budget_ms".equals(key)) {
            Integer v = parseInt(value, key, lineNo, warnings);
            if (v != null) {
                b.uploadBudgetMs(clampWarn(v, ChronicConfig.MIN_UPLOAD_BUDGET_MS,
                        ChronicConfig.MAX_UPLOAD_BUDGET_MS, key, lineNo, warnings));
            }
        } else if ("chunk_update_speed".equals(key)) {
            Integer v = parseInt(value, key, lineNo, warnings);
            if (v != null) {
                b.chunkUpdateSpeed(clampWarn(v, ChronicConfig.MIN_UPDATE_SPEED,
                        ChronicConfig.MAX_UPDATE_SPEED, key, lineNo, warnings));
            }
        } else if ("debug_overlay".equals(key)) {
            Boolean v = parseBool(value, key, lineNo, warnings);
            if (v != null) b.debugOverlay(v);
        } else if ("smooth_lighting".equals(key)) {
            ChronicConfig.SmoothLightingMode v = parseEnum(
                    ChronicConfig.SmoothLightingMode.class, value, key, lineNo, warnings);
            if (v != null) b.smoothLightingMode(v);
        } else if ("leaves".equals(key)) {
            ChronicConfig.LeavesMode v = parseEnum(
                    ChronicConfig.LeavesMode.class, value, key, lineNo, warnings);
            if (v != null) b.leavesMode(v);
        } else {
            warnings.add("line " + lineNo + ": unknown key '" + key + "', ignored");
        }
    }

    private static int clampWarn(int v, int min, int max, String key,
                                 int lineNo, List<String> warnings) {
        int clamped = ChronicConfig.clamp(v, min, max);
        if (clamped != v) {
            warnings.add("line " + lineNo + ": " + key + "=" + v
                    + " out of range [" + min + ", " + max + "], clamped to " + clamped);
        }
        return clamped;
    }

    private static Integer parseInt(String value, String key, int lineNo,
                                    List<String> warnings) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            warnings.add("line " + lineNo + ": " + key + "='" + value
                    + "' is not an integer, keeping default");
            return null;
        }
    }

    private static Boolean parseBool(String value, String key, int lineNo,
                                     List<String> warnings) {
        String v = value.toLowerCase(Locale.ROOT);
        if ("true".equals(v) || "yes".equals(v) || "on".equals(v)) return Boolean.TRUE;
        if ("false".equals(v) || "no".equals(v) || "off".equals(v)) return Boolean.FALSE;
        warnings.add("line " + lineNo + ": " + key + "='" + value
                + "' is not a boolean, keeping default");
        return null;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String value,
                                                   String key, int lineNo,
                                                   List<String> warnings) {
        String v = value.toUpperCase(Locale.ROOT);
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(v)) {
                return constant;
            }
        }
        warnings.add("line " + lineNo + ": " + key + "='" + value
                + "' is not a valid value, keeping default");
        return null;
    }
}
