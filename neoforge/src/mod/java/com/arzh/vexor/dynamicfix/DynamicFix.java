package com.arzh.vexor.dynamicfix;

import com.arzh.vexor.dynamicfix.command.DynamicFixCommands;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.arzh.vexor.dynamicfix.resources.ReloadExecutor;
import com.arzh.vexor.dynamicfix.util.ClassInfoManager;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.lang.management.ManagementFactory;
import java.util.concurrent.ExecutorService;

/** Entry point holding the shared logger, identity and lifecycle hooks. */
public class DynamicFix {
    public static final Logger LOGGER = LogManager.getLogger("vexor");
    public static final String MODID = "dynamicfix";
    public static String NAME = "vexor";
    public static DynamicFix INSTANCE;

    /** Guards against building the blockstate caches a second time. */
    public static boolean runningFirstInjection = false;

    private static volatile ExecutorService reloadExecutor;

    private static ExecutorService chooseReloadExecutor() {
        boolean dedicated = DynamicFixMixinPlugin.instance != null
                && DynamicFixMixinPlugin.instance
                .isOptionEnabled("perf.dedicated_reload_executor.ReloadExecutor");
        return dedicated ? ReloadExecutor.createCustomResourceReloadExecutor()
                : Util.backgroundExecutor();
    }

    public static ExecutorService resourceReloadExecutor() {
        ExecutorService executor = reloadExecutor;
        if (executor == null) {
            executor = chooseReloadExecutor();
            reloadExecutor = executor;
        }
        return executor;
    }

    public static void runAuditIfRequested() {
        boolean exitAfterAudit = Boolean.getBoolean("vexor.fixes.auditAndExit");
        if (!exitAfterAudit && !Boolean.getBoolean("vexor.fixes.auditMixinsAtStart")) {
            return;
        }
        MixinEnvironment.getCurrentEnvironment().audit();
        if (exitAfterAudit) {
            // Stop cleanly first so crash reporters do not flag the audit exit.
            Minecraft.getInstance().stop();
            System.exit(0);
        }
    }

    public DynamicFix() {
        INSTANCE = this;
        boolean snapshotEgg = DynamicFixMixinPlugin.instance
                .isOptionEnabled("feature.snapshot_easter_egg.NameChange");
        if (snapshotEgg && !SharedConstants.getCurrentVersion().isStable()) {
            NAME = "PreemptiveFix";
        }
        DynamicFixPlatformHooks.INSTANCE.onServerCommandRegister(DynamicFixCommands::register);
    }

    public void onServerStarted() {
        if (DynamicFixPlatformHooks.INSTANCE.isDedicatedServer()) {
            if (DynamicFixMixinPlugin.instance.isOptionEnabled("feature.measure_time.ServerLoad")) {
                float seconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000f;
                LOGGER.warn("Dedicated server took " + seconds + " seconds to load");
            }
            DynamicFixPlatformHooks.INSTANCE.onLaunchComplete();
        }
        ClassInfoManager.clear();
    }

    @SuppressWarnings("ConstantValue")
    public void onServerDead(MinecraftServer server) {
        // Drop chunk bookkeeping so a retained server reference cannot pin world data.
        try {
            for (ServerLevel level : server.getAllLevels()) {
                ChunkMap chunks = level.getChunkSource().chunkMap;
                // Null checks cover mods that swap in their own chunk system.
                if (chunks.updatingChunkMap != null) {
                    chunks.updatingChunkMap.clear();
                }
                if (chunks.visibleChunkMap != null) {
                    chunks.visibleChunkMap.clear();
                }
                if (chunks.pendingUnloads != null) {
                    chunks.pendingUnloads.clear();
                }
            }
        } catch (RuntimeException failure) {
            LOGGER.error("Couldn't clear chunk data", failure);
        }
    }
}
