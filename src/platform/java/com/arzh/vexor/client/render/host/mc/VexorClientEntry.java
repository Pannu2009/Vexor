package com.arzh.vexor.client.render.host.mc;

import com.arzh.vexor.client.render.core.VexorSettings;
import com.arzh.vexor.client.render.host.lifecycle.FailOpenGuard;
import com.arzh.vexor.client.render.host.lifecycle.RendererOwnership;
import com.arzh.vexor.client.render.host.settings.OverlayHook;
import com.arzh.vexor.client.render.host.settings.ScreenAdapter;
import com.arzh.vexor.client.render.host.settings.SettingsStore;
import com.arzh.vexor.client.render.host.settings.UnifiedSettings;
import com.arzh.vexor.client.render.screen.PerfOverlay;
import com.arzh.vexor.client.render.screen.PerfSampler;
import com.arzh.vexor.client.render.screen.SettingsScreen;
import com.arzh.vexor.client.render.extras.ClientExtrasSettings;
import com.arzh.vexor.client.render.extras.ExtrasSettingsBridge;
import com.arzh.vexor.client.render.host.settings.FeatureArea;
import com.arzh.vexor.client.render.textbatch.mc.TextBatchHooks;
import com.arzh.vexor.diag.FeatureRegistry;
import com.arzh.vexor.diag.LeakWatchHooks;
import com.arzh.vexor.logic.MobGoalSettings;
import com.arzh.vexor.logic.mc.MobGoalEventAdapter;
import com.arzh.vexor.logic.mc.RecipeClientSyncHook;
import com.arzh.vexor.logic.mc.RecipeLookupWiring;
import com.arzh.vexor.logic.wiring.LogicServices;
import com.arzh.vexor.logic.wiring.LogicWiringConfig;
import com.arzh.vexor.logic.wiring.NeoForgeLogicEvents;
import com.arzh.vexor.startup.host.StartupMemoryHook;
import com.arzh.vexor.tick.mc.EntityRenderWiring;
import com.arzh.vexor.tick.mc.EntityTickWiring;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * VEXOR wired-test entrypoint (0.0.2-wired-test).
 * Terrain takeover is NOT wired: vanilla renders terrain, VEXOR provides
 * settings screen, Video Settings button and FPS overlay, all fail-open.
 */
@Mod(value = VexorClientEntry.MOD_ID, dist = Dist.CLIENT)
public final class VexorClientEntry {

    public static final String MOD_ID = "vexor";
    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR");
    private static final String[] OTHER_RENDERER_MOD_IDS = {
            "majium", "sodium", "embeddium", "iris", "entityculling", "chloride"
    };

    private final Path configFile;
    private final UnifiedSettings settings;
    private final ScreenAdapter screenAccess;
    private final VexorSettings coreSettings = new VexorSettings();
    private final RendererOwnership ownership;
    private final FailOpenGuard guard;
    private final PerfSampler perfSampler = new PerfSampler();
    private final OverlayHook overlay;
    private boolean overlayErrorLogged;
    // Session-only: a draw failure stops the overlay for this run
    // without rewriting the user's saved perfOverlay preference.
    private boolean overlayBroken;
    private final ClientExtrasSettings extrasSettings = new ClientExtrasSettings();
    private ExtrasRenderHooks extrasHooks;
    private EntityTickWiring entityTickWiring;
    private EntityRenderWiring entityRenderWiring;

    public VexorClientEntry(IEventBus modBus, ModContainer container) {
        Path cfg;
        try {
            cfg = FMLPaths.CONFIGDIR.get().resolve("vexor.properties");
        } catch (Throwable t) {
            cfg = Path.of("config", "vexor.properties");
        }
        configFile = cfg;
        UnifiedSettings loaded;
        try {
            loaded = SettingsStore.load(configFile);
        } catch (Throwable t) {
            LOGGER.warn("VEXOR settings load failed, using defaults", t);
            loaded = new UnifiedSettings();
        }
        settings = loaded;
        settings.sanitise();
        settings.applyTo(coreSettings);
        screenAccess = new ScreenAdapter(settings);
        overlay = new OverlayHook(perfSampler, settings);
        ownership = new RendererOwnership(coreSettings,
                VexorClientEntry::otherRendererPresent);
        guard = new FailOpenGuard(ownership);
        forceVanilla();
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (modContainer, parent) -> new SettingsScreen(parent,
                        screenAccess, this::applySettings));
        modBus.addListener(this::onClientSetup);
        modBus.addListener(this::onRegisterGuiLayers);
        NeoForge.EVENT_BUS.addListener(this::onScreenInit);
        wireFeatures(modBus);
        LOGGER.info("VEXOR wired-test registered; owner={} ({}) terrain=vanilla",
                ownership.current(), ownership.lastReason());
    }

    // Every feature hook registers fail-open: one broken lane must never
    // stop the mod loading or take vanilla behaviour down with it.
    private void wireFeatures(IEventBus modBus) {
        try {
            for (String line : FeatureRegistry.defaults().diagnosticsLogLines()) {
                LOGGER.info(line);
            }
        } catch (Throwable t) {
            LOGGER.warn("VEXOR feature registry log failed", t);
        }
        guard.run("startup-memory", () ->
                new StartupMemoryHook(modBus, () -> settings.enabled));
        guard.run("extras", () -> {
            ExtrasSettingsBridge.apply(settings, extrasSettings);
            extrasHooks = new ExtrasRenderHooks(extrasSettings);
            extrasHooks.refreshSettings();
            if (!otherRendererPresent()) {
                extrasHooks.register();
            } else {
                LOGGER.info("VEXOR extras stand down: other renderer present");
            }
        });
        guard.run("text-batch", () -> TextBatchHooks.register(
                () -> false, atlasId -> null, msg -> LOGGER.warn(msg)));
        guard.run("entity-tick", () -> {
            entityTickWiring = new EntityTickWiring();
            entityTickWiring.register(NeoForge.EVENT_BUS);
            entityTickWiring.reconfigure(settings.throttleEntityTicks());
        });
        guard.run("entity-render", () -> {
            entityRenderWiring = new EntityRenderWiring();
            entityRenderWiring.register(NeoForge.EVENT_BUS);
            entityRenderWiring.reconfigure(settings.skipDistantEntityRender());
        });
        guard.run("mob-goal", () -> new MobGoalEventAdapter(
                MobGoalSettings.disabledByDefault(),
                () -> settings.gate(FeatureArea.LOGIC_THROTTLES)).register());
        guard.run("recipe-cache", () -> {
            RecipeLookupWiring.register();
            RecipeClientSyncHook.register();
        });
        guard.run("logic-events", () -> NeoForgeLogicEvents.install(
                new LogicServices(new LogicWiringConfig(), LOGGER::warn),
                LOGGER::warn));
        guard.run("leak-watch", () -> LOGGER.info(
                "VEXOR leak watch ready (default off): {}",
                new LeakWatchHooks().counters().render()));
    }

    private void forceVanilla() {
        try {
            ownership.evaluate();
            ownership.forceVanilla(
                    "0.0.2-wired-test: terrain draw observation only, vanilla draws");
        } catch (Throwable t) {
            LOGGER.warn("VEXOR ownership evaluate failed, vanilla by default", t);
        }
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> guard.run("client-setup", this::forceVanilla));
    }

    private void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "perf_overlay"),
                (graphics, deltaTracker) -> {
                    if (!settings.perfOverlay || overlayBroken) {
                        return;
                    }
                    try {
                        overlay.onFrame();
                        Minecraft minecraft = Minecraft.getInstance();
                        if (minecraft != null && minecraft.font != null) {
                            PerfOverlay.render(graphics, minecraft.font,
                                    minecraft.getWindow().getGuiScaledWidth(),
                                    perfSampler);
                        }
                    } catch (Throwable t) {
                        if (!overlayErrorLogged) {
                            overlayErrorLogged = true;
                            LOGGER.warn("VEXOR overlay failed, disabling draw", t);
                        }
                        overlayBroken = true;
                    }
                });
    }

    private void onScreenInit(ScreenEvent.Init.Post event) {
        try {
            Screen screen = event.getScreen();
            if (!(screen instanceof VideoSettingsScreen)) {
                return;
            }
            Button button = Button.builder(
                            Component.translatable("vexor.screen.open_button"),
                            pressed -> Minecraft.getInstance().setScreen(
                                    new SettingsScreen(screen, screenAccess,
                                            this::applySettings)))
                    .bounds(screen.width - 112, 8, 100, 20)
                    .build();
            event.addListener(button);
        } catch (Throwable t) {
            LOGGER.warn("VEXOR video-settings button failed", t);
        }
    }

    public void applySettings() {
        guard.run("apply-settings", () -> {
            settings.sanitise();
            settings.applyTo(coreSettings);
            ExtrasSettingsBridge.apply(settings, extrasSettings);
            if (extrasHooks != null) {
                extrasHooks.refreshSettings();
            }
            if (entityTickWiring != null) {
                entityTickWiring.reconfigure(settings.throttleEntityTicks());
            }
            if (entityRenderWiring != null) {
                entityRenderWiring.reconfigure(settings.skipDistantEntityRender());
            }
            forceVanilla();
            try {
                SettingsStore.save(configFile, settings);
            } catch (Throwable t) {
                LOGGER.warn("VEXOR settings save failed", t);
            }
            LOGGER.info("VEXOR settings applied; owner={} ({})",
                    ownership.current(), ownership.lastReason());
        });
    }

    private static boolean otherRendererPresent() {
        try {
            ModList modList = ModList.get();
            if (modList == null) {
                return false;
            }
            for (String modId : OTHER_RENDERER_MOD_IDS) {
                if (modList.isLoaded(modId)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
