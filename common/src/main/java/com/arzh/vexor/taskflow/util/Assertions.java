package com.arzh.vexor.taskflow.util;

/**
 * Always-on assertions for internal invariants. Unlike the {@code assert}
 * keyword these checks run regardless of JVM flags.
 */
public final class Assertions {

    private Assertions() {
    }

    public static void assertTrue(boolean value) {
        if (!value) {
            throw new AssertionError();
        }
    }

    public static void assertTrue(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    public static void assertTrue(boolean state, String format, Object... args) {
        if (!state) {
            throw new AssertionError(String.format(format, args));
        }
    }
}
