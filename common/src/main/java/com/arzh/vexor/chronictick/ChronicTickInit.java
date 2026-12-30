package com.arzh.vexor.chronictick;

import com.arzh.vexor.chronictick.config.ChronicTickConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point for the ChronicTick module inside Vexor.
 *
 * <p>ChronicTick is a module of the Vexor mod, not a separate mod, so this
 * class carries no {@code @Mod} annotation of its own. The main Vexor mod
 * class constructs it during mod construction with the same event bus and
 * container NeoForge hands to the mod:
 *
 * <pre>{@code
 * public Vexor(IEventBus modEventBus, ModContainer container) {
 *     new ChronicTickInit(modEventBus, container);
 * }
 * }</pre>
 *
 * <p>Construction registers the COMMON config and listens for its load and
 * reload events so the live options snapshot stays current. Nothing else is
 * registered here: optimisation areas hook in through their own mixins and
 * read {@link ChronicTickConfig#options()}.
 */
public final class ChronicTickInit {

    private static final Logger LOGGER = LoggerFactory.getLogger("Vexor/ChronicTick");

    private static boolean initialised;

    public ChronicTickInit(IEventBus modEventBus, ModContainer container) {
        synchronized (ChronicTickInit.class) {
            if (initialised) {
                LOGGER.warn("ChronicTickInit constructed twice; ignoring the second call.");
                return;
            }
            initialised = true;
        }

        container.registerConfig(
                ModConfig.Type.COMMON, ChronicTickConfig.SPEC, ChronicTickConfig.FILE_NAME);

        modEventBus.addListener(this::onConfigLoading);
        modEventBus.addListener(this::onConfigReloading);

        LOGGER.info("ChronicTick initialised (config: {}).", ChronicTickConfig.FILE_NAME);
    }

    private void onConfigLoading(ModConfigEvent.Loading event) {
        refreshIfOurs(event);
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        refreshIfOurs(event);
    }

    private void refreshIfOurs(ModConfigEvent event) {
        if (event.getConfig().getSpec() != ChronicTickConfig.SPEC) {
            return;
        }
        ChronicTickConfig.refresh();
        if (ChronicTickConfig.options().debugLogging()) {
            LOGGER.info("ChronicTick options refreshed: {}", ChronicTickConfig.options());
        }
    }
}
