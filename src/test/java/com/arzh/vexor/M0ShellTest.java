package com.arzh.vexor;

import static org.junit.jupiter.api.Assertions.*;
import com.arzh.vexor.config.EarlyConfig;
import com.arzh.vexor.core.ModuleRegistry;
import com.arzh.vexor.profiler.Profiler;
import com.arzh.vexor.watchdog.Watchdog;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class M0ShellTest {
    private ModuleRegistry.VexorModule module(String id, boolean core, boolean fail) {
        return new ModuleRegistry.VexorModule() {
            public String id() { return id; }
            public ModuleRegistry.Side side() { return ModuleRegistry.Side.BOTH; }
            public boolean core() { return core; }
            public void init() throws Exception { if (fail) throw new Exception("boom"); }
        };
    }

    @Test void registryIsolatesNonCoreFailure() {
        ModuleRegistry r = new ModuleRegistry();
        r.register(module("core", true, false));
        r.register(module("bad", false, true));
        r.initAll(ModuleRegistry.Side.CLIENT, Set.of());
        assertEquals(ModuleRegistry.State.READY, r.status("core").state());
        assertEquals(ModuleRegistry.State.FAILED, r.status("bad").state());
        r.shutdownAll();
        assertEquals(ModuleRegistry.State.SHUTDOWN, r.status("core").state());
    }

    @Test void registryRejectsDuplicatesAndHonoursKill() {
        ModuleRegistry r = new ModuleRegistry();
        r.register(module("a", false, false));
        assertThrows(IllegalStateException.class, () -> r.register(module("a", false, false)));
        r.initAll(ModuleRegistry.Side.SERVER, Set.of("a"));
        assertEquals(ModuleRegistry.State.DISABLED, r.status("a").state());
    }

    @Test void earlyConfigDefaultsAndGatePrecedence() {
        EarlyConfig.Snapshot s = EarlyConfig.parse("safe_mode=true\nkill_modules=x, y\n", 7L);
        assertTrue(s.safeMode());
        assertEquals(Set.of("x", "y"), s.killedModules());
        assertEquals(EarlyConfig.GateReason.SAFE_MODE, EarlyConfig.gate(s, "x", true, true));
        EarlyConfig.Snapshot d = EarlyConfig.parse("not a property line {{{", 1L);
        assertFalse(d.safeMode());
        assertEquals(EarlyConfig.GateReason.ENABLED, EarlyConfig.gate(d, "x", null, true));
        assertEquals(EarlyConfig.GateReason.CONFIG_OFF, EarlyConfig.gate(d, "x", false, true));
    }

    @Test void profilerRingIsBounded() {
        Profiler p = new Profiler();
        for (int i = 0; i < p.capacity() + 10; i++) p.record(Profiler.Section.TICK, 100L);
        assertEquals(p.capacity() + 10L, p.totalRecorded());
        assertEquals(p.capacity(), p.countFor(Profiler.Section.TICK));
    }

    @Test void watchdogObserveOnly() {
        AtomicLong now = new AtomicLong(1000L);
        Watchdog w = new Watchdog(now::get);
        assertTrue(w.overdue().isEmpty());
        w.watch("tick", 500L);
        now.set(2000L);
        assertEquals(1000L, w.overdue().get("tick"));
        w.heartbeat("tick");
        assertTrue(w.overdue().isEmpty());
    }
}
