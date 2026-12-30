package com.arzh.vexor.dynamicfix;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.api.constants.IntegrationConstants;
import com.arzh.vexor.dynamicfix.api.entrypoint.DynamicFixClientIntegration;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.arzh.vexor.dynamicfix.util.ClassInfoManager;
import com.arzh.vexor.dynamicfix.world.IntegratedWatchdog;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MemoryReserve;

import java.lang.management.ManagementFactory;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client-side coordinator: branding for the debug screen, reflective loading
 * of third-party client integrations, and the launch / world-load timers that
 * feed the optional timing log lines.
 */
public class DynamicFixClient {
    public static DynamicFixClient INSTANCE;
    public static long worldLoadStartTime = -1;
    public static float gameStartTimeSeconds = -1;
    public static boolean recipesUpdated;
    public static boolean tagsUpdated = false;
    public static List<DynamicFixClientIntegration> CLIENT_INTEGRATIONS = new CopyOnWriteArrayList<>();

    private static int renderTicksSinceReady;

    public String brandingString = null;

    public DynamicFixClient() {
        INSTANCE = this;
        MemoryReserve.release();
        brandingString = buildBranding();
        loadIntegrations();
        announceDynamicResources();
    }

    private static String buildBranding() {
        if (!option("feature.branding.F3Screen")) {
            return null;
        }
        StringBuilder text = new StringBuilder(DynamicFix.NAME)
                .append(' ')
                .append(DynamicFixPlatformHooks.INSTANCE.getVersionString());
        FeatureLevel level = DynamicFixMixinPlugin.activeFeatureLevel();
        if (level != FeatureLevel.GA) {
            text.append('[').append(level.name()).append(']');
        }
        return text.toString();
    }

    private static void loadIntegrations() {
        Collection<String> classNames = DynamicFixPlatformHooks.INSTANCE.getCustomModOptions()
                .get(IntegrationConstants.CLIENT_INTEGRATION_CLASS);
        for (String className : classNames) {
            try {
                Object created = Class.forName(className).getDeclaredConstructor().newInstance();
                CLIENT_INTEGRATIONS.add((DynamicFixClientIntegration) created);
            } catch (ReflectiveOperationException | ClassCastException failure) {
                DynamicFix.LOGGER.error("Could not instantiate integration {}", className, failure);
            }
        }
    }

    private static void announceDynamicResources() {
        if (!option("perf.dynamic_resources.FireIntegrationHook")) {
            return;
        }
        CLIENT_INTEGRATIONS.forEach(integration -> integration.onDynamicResourcesStatusChange(true));
    }

    private static boolean option(String key) {
        return DynamicFixMixinPlugin.instance.isOptionEnabled(key);
    }

    public void resetWorldLoadStateMachine() {
        renderTicksSinceReady = 0;
        worldLoadStartTime = -1;
        recipesUpdated = false;
        tagsUpdated = false;
    }

    public void onGameLaunchFinish() {
        if (gameStartTimeSeconds >= 0) {
            return;
        }
        gameStartTimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000f;
        if (option("feature.measure_time.GameLoad")) {
            DynamicFix.LOGGER.warn("Game took " + gameStartTimeSeconds + " seconds to start");
        }
        DynamicFixPlatformHooks.INSTANCE.onLaunchComplete();
        ClassInfoManager.clear();
    }

    public void onRecipesUpdated() {
        recipesUpdated = true;
    }

    public void onTagsUpdated() {
        tagsUpdated = true;
    }

    public void onRenderTickEnd() {
        boolean readyToReport = recipesUpdated && tagsUpdated
                && worldLoadStartTime != -1
                && Minecraft.getInstance().player != null;
        if (!readyToReport || renderTicksSinceReady++ < 10) {
            return;
        }
        float loadSeconds = (System.nanoTime() - worldLoadStartTime) / 1_000_000_000f;
        if (option("feature.measure_time.WorldLoad")) {
            DynamicFix.LOGGER.warn("Time from main menu to in-game was " + loadSeconds + " seconds");
            DynamicFix.LOGGER.warn("Total time to load game and open world was "
                    + (loadSeconds + gameStartTimeSeconds) + " seconds");
        }
        resetWorldLoadStateMachine();
    }

    public void onServerStarted(MinecraftServer server) {
        if (option("feature.integrated_server_watchdog.IntegratedWatchdog")) {
            new IntegratedWatchdog(server).start();
        }
    }
}
