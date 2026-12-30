package com.arzh.vexor.swiftdraw;

import com.arzh.vexor.swiftdraw.apiimpl.ApiAccessImpl;
import com.arzh.vexor.swiftdraw.api.SwiftDrawApi;
import com.arzh.vexor.swiftdraw.compat.IrisCompat;
import com.arzh.vexor.swiftdraw.feature.core.SwiftDrawConfig;
import com.arzh.vexor.swiftdraw.feature.core.SwiftDrawRuntimeConfig;
import com.arzh.vexor.swiftdraw.feature.sign_text_buffering.SignTextCache;
import com.arzh.vexor.swiftdraw.service.PlatformService;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.lwjgl.opengl.GL11C;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/**
 * SwiftDraw entry point and lifecycle. Owns the loaded config, the
 * runtime config snapshot and the optional sign-text cache.
 */
public final class SwiftDraw {

    public static final Logger LOGGER = LoggerFactory.getLogger("vexor");

    /** Name of the current on-disk config file. */
    public static final String CONFIG_FILE_NAME = "vexor-swiftdraw.toml";
    /** Previous config file, read once for migration when the new file is absent. */
    static final String LEGACY_CONFIG_FILE_NAME = "vexor-batching.json";

    public static String VERSION;
    public static SwiftDrawConfig config;
    public static SwiftDrawRuntimeConfig runtimeConfig;
    public static SignTextCache signTextCache;

    private SwiftDraw() {
    }

    /** Loads config, applies conflict rules, registers the API. Idempotent. */
    public static void earlyInit() {
        if (config != null) {
            return;
        }
        loadConfig();
        applyConfigConflictRules();
        createRuntimeConfig();
        SwiftDrawApi.setApiImpl(new ApiAccessImpl());
        VERSION = PlatformService.INSTANCE.getModVersion("vexor")
            .orElseThrow(() -> new NullPointerException("vexor mod container not found"));
    }

    private static void applyConfigConflictRules() {
        if (config.experimental_screen_batching && !config.hud_batching) {
            LOGGER.warn("Screen batching needs HUD batching, which is disabled. Turning screen batching off.");
            config.experimental_screen_batching = false;
        }
        boolean conflictsHandled = !config.debug_only_and_not_recommended_disable_mod_conflict_handling;
        if (conflictsHandled && config.experimental_sign_text_buffering
                && PlatformService.INSTANCE.getModVersion("effective").isPresent()) {
            LOGGER.warn("Effective mod detected. Turning sign text buffering off.");
            config.experimental_sign_text_buffering = false;
        }
    }

    /** Runs once the window/GL context exists: GPU checks and Iris hookup. */
    public static void windowInit() {
        String vendor = GL11C.glGetString(GL11C.GL_VENDOR);
        String renderer = GL11C.glGetString(GL11C.GL_RENDERER);
        String glVersion = GL11C.glGetString(GL11C.GL_VERSION);
        LOGGER.info("Initializing vexor {} on {} ({}) with OpenGL {}", VERSION, renderer, vendor, glVersion);

        Objects.requireNonNull(config, "Config not loaded yet");
        Objects.requireNonNull(runtimeConfig, "Runtime config not created yet");

        if (config.fast_buffer_upload && isAppleVendor(vendor)
                && !config.debug_only_and_not_recommended_disable_hardware_conflict_handling) {
            LOGGER.warn("Apple GPU detected. Disabling fast buffer upload for this session.");
            runtimeConfig.fast_buffer_upload = false;
        }
        if (!config.debug_only_and_not_recommended_disable_mod_conflict_handling) {
            PlatformService.INSTANCE.getModVersion("iris").ifPresent(version -> {
                LOGGER.info("Found Iris {}. Enabling compatibility.", version);
                IrisCompat.init();
            });
        }
    }

    private static boolean isAppleVendor(String vendor) {
        return vendor != null && vendor.toLowerCase(Locale.ROOT).startsWith("apple");
    }

    /** Creates the sign-text cache when that feature is enabled. */
    public static void lateInit() {
        if (config.experimental_sign_text_buffering) {
            signTextCache = new SignTextCache();
            ReloadableResourceManager resources =
                (ReloadableResourceManager) Minecraft.getInstance().getResourceManager();
            resources.registerReloadListener(signTextCache);
        }
    }

    public static void onWorldJoin() {
        if (signTextCache != null) {
            signTextCache.clearCache();
        }
    }

    /**
     * Reads the TOML config (migrating the legacy JSON file on first run),
     * falls back to defaults on any problem, then rewrites the file in
     * canonical form so every key is present.
     */
    public static void loadConfig() {
        Path configDir = PlatformService.INSTANCE.getConfigDirectory();
        Path configFile = configDir.resolve(CONFIG_FILE_NAME);
        SwiftDrawConfig loaded = null;
        try {
            if (Files.isRegularFile(configFile)) {
                loaded = SwiftDrawConfig.fromToml(Files.readString(configFile));
            } else {
                Path legacyFile = configDir.resolve(LEGACY_CONFIG_FILE_NAME);
                if (Files.isRegularFile(legacyFile)) {
                    loaded = SwiftDrawConfig.fromLegacyJson(Files.readString(legacyFile));
                    LOGGER.info("Migrated {} to {}", LEGACY_CONFIG_FILE_NAME, CONFIG_FILE_NAME);
                }
            }
        } catch (Throwable e) {
            LOGGER.error("Failed to load vexor config. Resetting it to defaults.", e);
            loaded = null;
        }
        config = loaded != null ? loaded : new SwiftDrawConfig();
        try {
            Files.createDirectories(configDir);
            Files.writeString(configFile, config.toToml());
        } catch (Throwable e) {
            LOGGER.error("Failed to save vexor config.", e);
        }
    }

    public static void createRuntimeConfig() {
        runtimeConfig = new SwiftDrawRuntimeConfig(config);
    }
}
