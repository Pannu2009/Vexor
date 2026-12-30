package com.arzh.vexor.debugmodule;

/**
 * Global safe-mode kill switch: {@code -Dvexor.safeMode=true} on the JVM
 * command line disables the gameplay/rendering optimisation modules
 * (ChronicTick, TickTrim, MemoryFix, CullForge, SwiftDraw) so a crash or
 * visual glitch can be bisected without editing per-module configs.
 *
 * <p>Deliberately dependency-free (no Minecraft/NeoForge/Mixin types) so
 * mixin config plugins can read it before any mod class loads. The value
 * is read once and cached; it cannot change mid-session, which matches
 * mixin application happening once at class-load time.
 */
public final class SafeMode {

    public static final String PROPERTY = "vexor.safeMode";

    private static final boolean ENABLED = parse(System.getProperty(PROPERTY));

    private SafeMode() {
    }

    public static boolean isEnabled() {
        return ENABLED;
    }

    /** Only an explicit {@code true} (any case, trimmed) enables safe mode. */
    static boolean parse(String value) {
        return value != null && value.trim().equalsIgnoreCase("true");
    }
}
