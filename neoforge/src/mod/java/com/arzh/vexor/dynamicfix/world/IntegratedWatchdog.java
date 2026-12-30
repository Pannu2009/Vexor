package com.arzh.vexor.dynamicfix.world;

import com.arzh.vexor.dynamicfix.duck.ITimeTrackingServer;
import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import java.util.OptionalLong;
import net.minecraft.DefaultUncaughtExceptionHandlerWithName;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * Watches the integrated server from the side: if a single tick runs far
 * past the threshold, log how long it has taken plus a thread dump so the
 * stall can be diagnosed. Exits once the server stops or is collected.
 */
public class IntegratedWatchdog extends Thread {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final long TICK_LIMIT_MILLIS = 40_000L;
    private static final long STARTUP_POLL_MILLIS = 10_000L;

    private final WeakReference<MinecraftServer> watchedServer;

    public IntegratedWatchdog(MinecraftServer server) {
        this.watchedServer = new WeakReference<>(server);
        setDaemon(true);
        setUncaughtExceptionHandler(new DefaultUncaughtExceptionHandlerWithName(LOGGER));
        setName("vexor integrated server watchdog");
    }

    /** Start time of the current tick, or empty when there is nothing to watch. */
    private OptionalLong currentTickStart() {
        MinecraftServer server = this.watchedServer.get();
        if (server == null || !server.isRunning()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(((ITimeTrackingServer) server).dynamicfix$getLastTickStartTime());
    }

    @Override
    public void run() {
        while (true) {
            OptionalLong tickStart = currentTickStart();
            if (tickStart.isEmpty()) {
                return;
            }
            if (tickStart.getAsLong() < 0) {
                // Server is up but has not ticked yet; check again later.
                sleepQuietly(STARTUP_POLL_MILLIS);
                continue;
            }
            long tickAge = Util.getMillis() - tickStart.getAsLong();
            if (tickAge > TICK_LIMIT_MILLIS) {
                LOGGER.error("A single server tick has taken {}, more than {} milliseconds",
                        tickAge, TICK_LIMIT_MILLIS);
                LOGGER.error(ThreadDumper.obtainThreadDump());
                tickAge = 0;
            }
            sleepQuietly(TICK_LIMIT_MILLIS - tickAge);
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            // Wake early and re-evaluate; the loop decides what happens next.
        }
    }
}
