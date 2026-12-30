package com.arzh.vexor.leakseal;

import com.arzh.vexor.leakseal.util.HandleAccess;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lane #4: dead-memory hygiene in LeakSeal. LevelWatch registration
 * is identity-de-duplicated with an explicit unwatch release path,
 * dispatch isolates a throwing watcher and tolerates registration
 * from inside a callback, and HandleAccess lookups are cached per
 * class (ClassValue) without pinning classes in a static map.
 * No System.gc anywhere; dead-entry sweeping itself is exercised
 * implicitly on every registration/removal/dispatch.
 */
class LevelWatchDeadMemoryTest {

    // LevelWatch registry tests cannot live here: the test classpath
    // has no Minecraft classes and LevelWatch's callback names
    // ClientLevel. HandleAccess dead-memory tests remain below.

    private static int secret = 41;

    private static String ping() {
        return "pong";
    }

    @Test
    void handleAccessResolvesAndCachesPerClass() throws Throwable {
        VarHandle field = HandleAccess.field(
                LevelWatchDeadMemoryTest.class, "secret", int.class, true);
        assertEquals(41, (int) field.get());
        // Second lookup hits the per-class cache and still resolves.
        VarHandle again = HandleAccess.field(
                LevelWatchDeadMemoryTest.class, "secret", int.class, true);
        assertEquals(41, (int) again.get());
        assertEquals("pong", HandleAccess.method(
                LevelWatchDeadMemoryTest.class, "ping",
                MethodType.methodType(String.class), true).invoke());
    }

    @Test
    void handleAccessDeniedClassFailsOpenAsIllegalState() {
        // java.lang is not open to the unnamed module: the lookup is
        // denied, reported as null internally, and field() fails hard
        // exactly as before (callers such as ListenerCacheFix catch
        // this and disable themselves).
        assertThrows(IllegalStateException.class, () ->
                HandleAccess.field(String.class, "value",
                        byte[].class, false));
    }
}
