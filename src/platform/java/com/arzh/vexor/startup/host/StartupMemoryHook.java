package com.arzh.vexor.startup.host;

import com.arzh.vexor.memory.MemoryPools;
import com.arzh.vexor.startup.StartupCoordinator;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BooleanSupplier;

/**
 * NeoForge lifecycle adapter for {@link StartupCoordinator} +
 * {@link MemoryPools}. Events only, no mixin: client setup and the
 * per-tick slice are both exposed by NeoForge, so there is no
 * justified injection point for VEXOR's own deferred work. (Deferring
 * or deduplicating vanilla/other-mod init would need mixins into
 * internals with no event; that is deliberately not attempted here —
 * unverified targets, and it is the part that would actually change
 * other code's behaviour.)
 *
 * <p>Lifecycle:
 * <ul>
 *   <li>Constructor (mod construction): listeners registered, nothing
 *       run. Subsystems register tasks/pools after this, any time
 *       before they are needed.</li>
 *   <li>{@code FMLClientSetupEvent}: one budgeted phase on the main
 *       thread via {@code enqueueWork} (client setup itself is
 *       parallel; deferred bodies are not assumed thread-safe).</li>
 *   <li>{@code ClientTickEvent.Post}: small slices until no pending
 *       work remains; idle ticks cost one {@code hasPending} check.</li>
 *   <li>{@code ClientPlayerNetworkEvent.LoggingOut}: pools cleared so
 *       world-scoped canonical entries do not leak into the next
 *       world/session. Startup tasks are not re-run.</li>
 * </ul>
 *
 * <p>Gate: the supplied master switch (the entrypoint passes
 * {@code () -> settings.enabled}) is re-read at every phase, so a
 * settings toggle takes effect on the next tick with no extra wiring.
 * Gate off means deferred work waits and pools refuse new entries;
 * the game runs exactly as without this hook.
 *
 * <p>Fail-open: every listener body is wrapped; a failure is logged
 * once (not per tick) and the hook goes quiet until a phase succeeds.
 * Diagnostics are logged once after client setup and once when the
 * pending queue first empties — no per-tick spam.
 *
 * <p>Compile status: NOT verified against NeoForge jars (none in this
 * tree). {@code FMLClientSetupEvent} + {@code enqueueWork} +
 * {@code NeoForge.EVENT_BUS} are already used by
 * {@code VexorClientEntry}; {@code ClientTickEvent.Post} and
 * {@code ClientPlayerNetworkEvent.LoggingOut} are the mechanisms named
 * in docs/PLATFORM.md's hook plan. Exact class/method spellings still
 * need a compile against 1.21.1 NeoForge before this ships.
 */
public final class StartupMemoryHook {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");

    /**
     * Client-setup slice. Client setup sits inside a multi-second
     * loading screen, so 25 ms of VEXOR's own optional work there is
     * noise, while still bounding a bad cost estimate to one frame-ish
     * stall. Remainder continues on tick slices.
     */
    public static final long CLIENT_SETUP_BUDGET_MS = 25L;

    /**
     * Per-tick slice: 2 ms of the 50 ms tick budget (4%). Deferred
     * work is optional by contract, so it never gets a bigger share;
     * a backlog drains over more ticks instead.
     */
    public static final long TICK_BUDGET_MS = 2L;

    private final StartupCoordinator coordinator = new StartupCoordinator();
    private final MemoryPools pools = new MemoryPools();
    private final BooleanSupplier masterGate;
    private boolean errorLogged;
    private boolean wasPending;

    public StartupMemoryHook(IEventBus modBus, BooleanSupplier masterGate) {
        this.masterGate = masterGate != null ? masterGate : () -> true;
        modBus.addListener(this::onClientSetup);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        NeoForge.EVENT_BUS.addListener(this::onLoggingOut);
    }

    /** For subsystems: register optional deferred init work. */
    public StartupCoordinator coordinator() {
        return coordinator;
    }

    /** For subsystems: register pools for gating/clearing/stats. */
    public MemoryPools pools() {
        return pools;
    }

    /** Push the current master-gate value into both cores. */
    public void applyGate() {
        boolean on;
        try {
            on = masterGate.getAsBoolean();
        } catch (Throwable t) {
            on = false; // unreadable gate = off, fail-open to vanilla
        }
        coordinator.setEnabled(on);
        pools.setEnabled(on);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            runPhase(StartupCoordinator.Phase.CLIENT_SETUP,
                    CLIENT_SETUP_BUDGET_MS);
            StartupCoordinator.Diagnostics d = coordinator.diagnostics();
            LOGGER.info("VEXOR startup/memory: gate={} tasks done={} "
                            + "failed={} skipped={} waiting={} pools={}",
                    d.enabled(), d.done(), d.failed(), d.skipped(),
                    d.waiting() + d.queuedPending(),
                    pools.diagnostics().pools());
        });
    }

    private void onClientTick(ClientTickEvent.Post event) {
        if (!coordinator.hasPending()) {
            return;
        }
        runPhase(StartupCoordinator.Phase.TICK, TICK_BUDGET_MS);
        if (wasPending && !coordinator.hasPending()) {
            StartupCoordinator.Diagnostics d = coordinator.diagnostics();
            LOGGER.info("VEXOR startup/memory: deferred work settled "
                            + "done={} failed={} skipped={} drainMs={}",
                    d.done(), d.failed(), d.skipped(),
                    d.drainNanosTotal() / 1_000_000L);
        }
        wasPending = coordinator.hasPending();
    }

    private void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        try {
            pools.clearAll();
        } catch (Throwable t) {
            logOnce("pool clear on logout failed", t);
        }
    }

    private void runPhase(StartupCoordinator.Phase phase, long budgetMs) {
        try {
            applyGate();
            coordinator.onPhase(phase, budgetMs);
            errorLogged = false;
        } catch (Throwable t) {
            logOnce("startup phase " + phase + " failed", t);
        }
    }

    private void logOnce(String what, Throwable t) {
        if (!errorLogged) {
            errorLogged = true;
            LOGGER.warn("VEXOR startup/memory: {}, continuing without it",
                    what, t);
        }
    }
}
