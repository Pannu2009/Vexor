package com.arzh.vexor.runtime;

/**
 * Minimal logging sink so the runtime stays free of Minecraft/loader types.
 * The NeoForge wiring adapts this to DebugModule.
 */
@FunctionalInterface
public interface RuntimeLogger {
    void log(String level, String module, String message);

    RuntimeLogger NOOP = (level, module, message) -> { };

    default void info(String module, String message) { log("INFO", module, message); }

    default void warn(String module, String message) { log("WARN", module, message); }

    default void error(String module, String message) { log("ERROR", module, message); }
}
