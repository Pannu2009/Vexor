package com.arzh.vexor.chronictick.mixin;

import com.arzh.vexor.chronictick.config.ChronicTickConfig;
import com.arzh.vexor.chronictick.config.ChronicTickOptions;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Mixin config plugin that gates ChronicTick mixins on the config switches.
 *
 * <p>Mixin application happens before NeoForge loads mod configs, so this
 * plugin reads the options itself, in order:
 * <ol>
 *   <li>system properties such as {@code -Dchronictick.enabled=false} or
 *       {@code -Dchronictick.block.hopper.enabled=false}, for quick testing;</li>
 *   <li>the {@code config/vexor-chronictick.toml} file, parsed tolerantly;</li>
 *   <li>the parity-safe defaults.</li>
 * </ol>
 *
 * <p>Fail-open: any failure while reading options, and any mixin whose area
 * is not recognised, results in the mixin being applied. Only an explicit
 * {@code false} for the master switch or the mixin's area stops a mixin.
 * This plugin never throws out of {@link #shouldApplyMixin}.
 */
public final class ChronicTickMixinPlugin implements IMixinConfigPlugin {

    private static final String[] SYSTEM_PROPERTY_KEYS = {
            "chronictick.enabled",
            "chronictick.world.enabled",
            "chronictick.chunk.enabled",
            "chronictick.ai.enabled",
            "chronictick.entity.enabled",
            "chronictick.block.enabled",
            "chronictick.block.hopper.enabled",
            "chronictick.shapes.enabled",
            "chronictick.collections.enabled",
            "chronictick.alloc.enabled",
            "chronictick.experimental.enabled",
            "chronictick.debugLogging"
    };

    private ChronicTickOptions earlyOptions;

    @Override
    public void onLoad(String mixinPackage) {
        earlyOptions = readEarlyOptions();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            ChronicTickOptions options = earlyOptions;
            if (options == null) {
                options = readEarlyOptions();
                earlyOptions = options;
            }
            return MixinGate.shouldApply(options, mixinClassName);
        } catch (Throwable failure) {
            // Fail open: a broken early config read must not strip mixins.
            return true;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
        // No target bookkeeping needed; gating is per-mixin in shouldApplyMixin.
    }

    @Override
    public List<String> getMixins() {
        // Mixins are listed in the mixin config JSON, not supplied dynamically.
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass,
                         String mixinClassName, IMixinInfo mixinInfo) {
        // No bytecode rewriting beyond what the mixins themselves declare.
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass,
                          String mixinClassName, IMixinInfo mixinInfo) {
        // Nothing to verify or clean up after application.
    }

    /**
     * Reads options from system properties layered over the config file.
     * Returns {@code null} on unexpected failure so the gate fails open;
     * a missing config file is normal on first launch and yields defaults
     * (plus any system-property overrides).
     */
    private ChronicTickOptions readEarlyOptions() {
        try {
            ChronicTickOptions options = ChronicTickOptions.defaults();

            Path configFile = Path.of("config", ChronicTickConfig.FILE_NAME);
            if (Files.isRegularFile(configFile)) {
                options = ChronicTickOptions.parseTomlLines(
                        Files.readAllLines(configFile));
            }

            java.util.Map<String, Boolean> overrides = new java.util.HashMap<>();
            for (String key : SYSTEM_PROPERTY_KEYS) {
                String value = System.getProperty(key);
                if (value != null) {
                    overrides.put(key, Boolean.valueOf(value.trim()));
                }
            }
            if (!overrides.isEmpty()) {
                options = overlay(options, overrides);
            }
            return options;
        } catch (Throwable failure) {
            return null;
        }
    }

    /** Applies explicit overrides on top of a base snapshot. */
    private static ChronicTickOptions overlay(ChronicTickOptions base,
                                              java.util.Map<String, Boolean> overrides) {
        ChronicTickOptions fromOverrides = ChronicTickOptions.fromMap(overrides);
        ChronicTickOptions.Builder builder = base.toBuilder();
        // Only keys actually present in the overrides may replace base values;
        // fromMap fills the rest with defaults, so check presence per key.
        if (overrides.containsKey("chronictick.enabled")) {
            builder.enabled(fromOverrides.enabled());
        }
        if (overrides.containsKey("chronictick.world.enabled")) {
            builder.worldEnabled(fromOverrides.worldEnabled());
        }
        if (overrides.containsKey("chronictick.chunk.enabled")) {
            builder.chunkEnabled(fromOverrides.chunkEnabled());
        }
        if (overrides.containsKey("chronictick.ai.enabled")) {
            builder.aiEnabled(fromOverrides.aiEnabled());
        }
        if (overrides.containsKey("chronictick.entity.enabled")) {
            builder.entityEnabled(fromOverrides.entityEnabled());
        }
        if (overrides.containsKey("chronictick.block.enabled")) {
            builder.blockEnabled(fromOverrides.blockEnabled());
        }
        if (overrides.containsKey("chronictick.block.hopper.enabled")) {
            builder.hopperEnabled(fromOverrides.hopperEnabled());
        }
        if (overrides.containsKey("chronictick.shapes.enabled")) {
            builder.shapesEnabled(fromOverrides.shapesEnabled());
        }
        if (overrides.containsKey("chronictick.collections.enabled")) {
            builder.collectionsEnabled(fromOverrides.collectionsEnabled());
        }
        if (overrides.containsKey("chronictick.alloc.enabled")) {
            builder.allocEnabled(fromOverrides.allocEnabled());
        }
        if (overrides.containsKey("chronictick.experimental.enabled")) {
            builder.experimentalEnabled(fromOverrides.experimentalEnabled());
        }
        if (overrides.containsKey("chronictick.debugLogging")) {
            builder.debugLogging(fromOverrides.debugLogging());
        }
        return builder.build();
    }
}
