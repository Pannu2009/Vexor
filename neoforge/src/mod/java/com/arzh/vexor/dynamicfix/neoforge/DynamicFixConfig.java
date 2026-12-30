package com.arzh.vexor.dynamicfix.neoforge;

import com.google.common.collect.ImmutableList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Common (both-sides) config values. */
public class DynamicFixConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static ModConfigSpec COMMON_CONFIG;

    public static ModConfigSpec.ConfigValue<List<? extends String>> BLACKLIST_ASYNC_JEI_PLUGINS;

    private static Set<ResourceLocation> parsedBlacklist;

    static {
        BLACKLIST_ASYNC_JEI_PLUGINS = BUILDER
                .comment("These JEI plugins will be loaded on the main thread")
                .defineList("blacklist_async_jei_plugins",
                        ImmutableList.of("jepb:jei_plugin"),
                        candidate -> candidate instanceof String text && text.contains(":"));
        COMMON_CONFIG = BUILDER.build();
    }

    /** Blacklisted JEI plugin ids, parsed once on first use. */
    public static Set<ResourceLocation> getJeiPluginBlacklist() {
        if (parsedBlacklist == null) {
            Set<ResourceLocation> parsed = new HashSet<>();
            for (String entry : BLACKLIST_ASYNC_JEI_PLUGINS.get()) {
                parsed.add(ResourceLocation.parse(entry));
            }
            parsedBlacklist = parsed;
        }
        return parsedBlacklist;
    }
}
