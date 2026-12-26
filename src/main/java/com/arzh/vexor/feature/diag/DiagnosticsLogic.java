package com.arzh.vexor.feature.diag;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure plain-text formatting of a diagnostics snapshot. No Minecraft,
 * NeoForge, logging, or I/O types: callers copy their state into the records
 * below and get back deterministic text safe to paste into a log or bug
 * report. Contains no personal data — only version, config generation,
 * safe-mode flag, and module id/state/health/reason as supplied.
 *
 * <p>Every field is sanitised before printing: control characters (including
 * newlines) become spaces, so one module always occupies exactly one line
 * and a crafted id or reason cannot forge extra snapshot lines. Overlong
 * fields and very long module lists are truncated with an explicit marker
 * rather than silently dropped. Null snapshots, lists, entries, and fields
 * never throw; they render as {@code unknown} / empty placeholders.
 */
public final class DiagnosticsLogic {
    /** Most module lines printed before an overflow line summarises the rest. */
    public static final int MAX_MODULE_LINES = 64;
    /** Cap for short fields (version, id, state, health), marker included. */
    public static final int MAX_FIELD_CHARS = 80;
    /** Cap for the free-text reason field, marker included. */
    public static final int MAX_REASON_CHARS = 160;

    private static final String UNKNOWN = "unknown";
    private static final String READY = "READY";
    private static final String DISABLED = "DISABLED";
    private static final String FAILED = "FAILED";

    /** One module's status, as plain strings so any registry can adapt. */
    public record ModuleLine(String id, String state, String health, String reason) {
        public ModuleLine {
            id = id == null ? "" : id;
            state = state == null ? "" : state;
            health = health == null ? "" : health;
            reason = reason == null ? "" : reason;
        }
    }

    /** Immutable snapshot input. Null list/entries are dropped, list is copied. */
    public record Snapshot(String version, boolean safeMode, long configGeneration,
                           List<ModuleLine> modules) {
        public Snapshot {
            version = version == null ? "" : version;
            if (modules == null) {
                modules = List.of();
            } else {
                List<ModuleLine> copy = new ArrayList<>(modules.size());
                for (ModuleLine module : modules) {
                    if (module != null) copy.add(module);
                }
                modules = List.copyOf(copy);
            }
        }
    }

    private DiagnosticsLogic() {}

    /**
     * One-line summary, byte-compatible with the existing
     * {@code Diagnostics.Snapshot.summaryLine()} format:
     * {@code VEXOR <version> modules ready <ready>/<total> safeMode=<bool> configGen=<n>}.
     */
    public static String summaryLine(Snapshot snapshot) {
        Snapshot snap = snapshot == null ? empty() : snapshot;
        return "VEXOR " + fieldOrUnknown(snap.version())
                + " modules ready " + countState(snap, READY) + "/" + snap.modules().size()
                + " safeMode=" + snap.safeMode()
                + " configGen=" + snap.configGeneration();
    }

    /** Convenience overload of {@link #summaryLine(Snapshot)}. */
    public static String summaryLine(String version, boolean safeMode, long configGeneration,
                                     List<ModuleLine> modules) {
        return summaryLine(new Snapshot(version, safeMode, configGeneration, modules));
    }

    /**
     * Full plain snapshot, one entry per line:
     * <pre>
     * VEXOR 0.1.1 modules ready 1/2 safeMode=false configGen=1
     * modules: ready=1 disabled=0 failed=1 other=0
     *   - culling [READY/OK]
     *   - xp-merge [FAILED/FAILED] IllegalStateException
     * </pre>
     * An empty module list renders a single {@code (no modules)} line, and
     * more than {@link #MAX_MODULE_LINES} modules end with
     * {@code ... (+N more modules)}. No trailing newline.
     */
    public static String format(Snapshot snapshot) {
        return String.join("\n", lines(snapshot));
    }

    /** Convenience overload of {@link #format(Snapshot)}. */
    public static String format(String version, boolean safeMode, long configGeneration,
                                List<ModuleLine> modules) {
        return format(new Snapshot(version, safeMode, configGeneration, modules));
    }

    /** The lines of {@link #format(Snapshot)}, as an unmodifiable list. */
    public static List<String> lines(Snapshot snapshot) {
        Snapshot snap = snapshot == null ? empty() : snapshot;
        List<ModuleLine> modules = snap.modules();
        long ready = countState(snap, READY);
        long disabled = countState(snap, DISABLED);
        long failed = countState(snap, FAILED);
        long other = modules.size() - ready - disabled - failed;

        List<String> out = new ArrayList<>(Math.min(modules.size(), MAX_MODULE_LINES) + 3);
        out.add(summaryLine(snap));
        out.add("modules: ready=" + ready + " disabled=" + disabled
                + " failed=" + failed + " other=" + other);
        if (modules.isEmpty()) {
            out.add("  (no modules)");
            return List.copyOf(out);
        }
        int shown = Math.min(modules.size(), MAX_MODULE_LINES);
        for (int i = 0; i < shown; i++) {
            out.add(moduleLine(modules.get(i)));
        }
        if (modules.size() > shown) {
            out.add("  ... (+" + (modules.size() - shown) + " more modules)");
        }
        return List.copyOf(out);
    }

    /**
     * Single module line: {@code   - <id> [<STATE>/<HEALTH>]} plus
     * {@code  <reason>} when a non-blank reason is present. Blank id, state,
     * or health render as {@code unknown}; a null module renders the same
     * way instead of throwing.
     */
    public static String moduleLine(ModuleLine module) {
        ModuleLine m = module == null ? new ModuleLine("", "", "", "") : module;
        StringBuilder sb = new StringBuilder("  - ");
        sb.append(fieldOrUnknown(m.id()))
                .append(" [").append(fieldOrUnknown(m.state()))
                .append('/').append(fieldOrUnknown(m.health())).append(']');
        String reason = clean(m.reason(), MAX_REASON_CHARS);
        if (!reason.isEmpty()) sb.append(' ').append(reason);
        return sb.toString();
    }

    /**
     * How many modules are in {@code state} (trimmed, case-insensitive, so
     * {@code "ready"} matches {@code "READY"}). Null snapshot or state counts 0.
     */
    public static long countState(Snapshot snapshot, String state) {
        if (snapshot == null || state == null) return 0;
        String wanted = state.trim();
        if (wanted.isEmpty()) return 0;
        long count = 0;
        for (ModuleLine module : snapshot.modules()) {
            if (module.state().trim().equalsIgnoreCase(wanted)) count++;
        }
        return count;
    }

    private static Snapshot empty() {
        return new Snapshot("", false, 0L, List.of());
    }

    private static String fieldOrUnknown(String value) {
        String cleaned = clean(value, MAX_FIELD_CHARS);
        return cleaned.isEmpty() ? UNKNOWN : cleaned;
    }

    /**
     * Control characters become spaces, ends are trimmed, and the result is
     * capped at {@code maxChars} with a trailing {@code ...} when truncated.
     */
    private static String clean(String value, int maxChars) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(value.length(), maxChars));
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c < 0x20 || c == 0x7F || c == 0x2028 || c == 0x2029 ? ' ' : c);
        }
        String cleaned = sb.toString().trim();
        if (cleaned.length() <= maxChars) return cleaned;
        return cleaned.substring(0, maxChars - 3).trim() + "...";
    }
}
