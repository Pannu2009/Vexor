package com.arzh.vexor.memoryfix.mixin.platform;

import com.arzh.vexor.memoryfix.mixin.config.IPlatformConfigHooks;
import com.arzh.vexor.memoryfix.mixin.config.MemoryFixConfig.Option;
import com.arzh.vexor.memoryfix.util.Constants;
import com.electronwill.nightconfig.core.ConfigSpec;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public class ConfigFileHandler implements IPlatformConfigHooks {
    private static final Logger LOGGER = LoggerFactory.getLogger("vexor-MemoryOverrides");

    @Override
    public void readAndUpdateConfig(List<Option> options) throws IOException {
        ConfigSpec spec = new ConfigSpec();
        for (Option option : options) {
            spec.define(option.getName(), option.getDefaultValue());
        }
        CommentedFileConfig configData = read(
                FMLPaths.CONFIGDIR.get().resolve("vexor-memory-mixin.toml"));
        for (Option option : options) {
            configData.setComment(option.getName(), option.getComment());
        }
        spec.correct(configData);
        configData.save();
        for (Option option : options) {
            option.set(configData::get);
        }
    }

    @Override
    public void collectDisabledOverrides(OverrideCallback disableOption) {
        for (var mod : FMLLoader.getLoadingModList().getMods()) {
            var maybeOverrides = mod.getConfigElement(Constants.DISABLED_OVERRIDES_KEY);
            if (maybeOverrides.isEmpty()) {
                continue;
            }
            if (maybeOverrides.get() instanceof List<?> overrides) {
                for (var override : overrides) {
                    if (override instanceof String overrideName) {
                        disableOption.addOverride(overrideName, mod.getModId());
                    } else {
                        LOGGER.warn("Override list for {} contains non-string {}",
                                mod.getModId(), override);
                    }
                }
            } else {
                LOGGER.warn("Overrides for {} are not a list: {}",
                        mod.getModId(), maybeOverrides.get());
            }
        }
    }

    private static CommentedFileConfig read(Path configPath) {
        CommentedFileConfig configData = CommentedFileConfig.builder(configPath)
                .sync()
                .preserveInsertionOrder()
                .build();
        configData.load();
        return configData;
    }
}
