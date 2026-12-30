package com.arzh.vexor.leakseal;

import com.arzh.vexor.leakseal.util.HandleAccess;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicInteger;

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

    static final class CountingWatcher implements LevelWatch {
        final AtomicInteger calls = new AtomicInteger();
        public void leakseal$levelChanged(
                net.minecraft.client.multiplayer.ClientLevel level) {
            calls.incrementAndGet();
        }
    }

    @Test
    void duplicateWatchKeepsOneEntryAndOneCallback() {
        CountingWatcher watcher = new CountingWatcher();
        int before = LevelWatch.Registry.size();
        try {
            LevelWatch.watch(watcher);
            LevelWatch.watch(watcher);
            LevelWatch.watch(watcher);
            assertEquals(before + 1, LevelWatch.Registry.size());
            LevelWatch.Registry.dispatch(null);
            assertEquals(1, watcher.calls.get());
        } finally {
            LevelWatch.unwatch(watcher);
        }
        assertEquals(before, LevelWatch.Registry.size());
    }

    @Test
    void throwingWatcherIsIsolatedAndCallbackMayRegister() {
        CountingWatcher good = new CountingWatcher();
        CountingWatcher late = new CountingWatcher();
        LevelWatch broken = level -> {
            throw new IllegalStateException("boom");
        };
        LevelWatch registrar = new LevelWatch() {
            public void leakseal$levelChanged(
                    net.minecraft.client.multiplayer.ClientLevel level) {
                // Registering from inside a callback must not throw
                // (previously: concurrent modification under the lock).
                LevelWatch.watch(late);
            }
        };
        try {
            LevelWatch.watch(broken);
            LevelWatch.watch(registrar);
            LevelWatch.watch(good);
            assertDoesNotThrow(() -> LevelWatch.Registry.dispatch(null));
            assertEquals(1, good.calls.get(),
                    "watcher after the throwing one still notified");
            assertEquals(0, late.calls.get(),
                    "registered mid-dispatch: not called for this swap");
            LevelWatch.Registry.dispatch(null);
            assertEquals(1, late.calls.get());
        } finally {
            LevelWatch.unwatch(broken);
            LevelWatch.unwatch(registrar);
            LevelWatch.unwatch(good);
            LevelWatch.unwatch(late);
        }
    }

    @Test
    void unwatchUnknownAndNullAreNoOps() {
        int before = LevelWatch.Registry.size();
        LevelWatch.unwatch(new CountingWatcher());
        LevelWatch.unwatch(null);
        LevelWatch.watch(null);
        assertEquals(before, LevelWatch.Registry.size());
    }

    // HandleAccess targets: private members of this test class.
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
