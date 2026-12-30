package com.arzh.vexor.chroniccore;

/**
 * Logging hook shaped exactly like DebugModule's surface
 * ({@code info/warn/error(String module, String message)} and
 * {@code recordThrowable(String context, Throwable)}), so host glue
 * wires it in four lines with no hard dependency from ChronicCore:
 *
 * <pre>{@code
 * ChronicLog log = new ChronicLog() {
 *     public void info(String m, String msg)  { DebugModule.info(m, msg); }
 *     public void warn(String m, String msg)  { DebugModule.warn(m, msg); }
 *     public void error(String m, String msg) { DebugModule.error(m, msg); }
 *     public void recordThrowable(String c, Throwable t) {
 *         DebugModule.recordThrowable(c, t);
 *     }
 * };
 * }</pre>
 */
public interface ChronicLog {

    void info(String module, String message);

    void warn(String module, String message);

    void error(String module, String message);

    default void recordThrowable(String context, Throwable throwable) {
        error(context, String.valueOf(throwable));
    }

    /** Discards everything. */
    ChronicLog NOOP = new ChronicLog() {
        @Override public void info(String module, String message) { }
        @Override public void warn(String module, String message) { }
        @Override public void error(String module, String message) { }
        @Override public void recordThrowable(String context, Throwable t) { }
    };

    /** Plain stdout form for tests and headless runs. */
    ChronicLog STDOUT = new ChronicLog() {
        @Override public void info(String m, String msg) { print("INFO", m, msg); }
        @Override public void warn(String m, String msg) { print("WARN", m, msg); }
        @Override public void error(String m, String msg) { print("ERROR", m, msg); }

        private void print(String level, String module, String message) {
            System.out.println("[" + level + "] [" + module + "] " + message);
        }
    };
}
