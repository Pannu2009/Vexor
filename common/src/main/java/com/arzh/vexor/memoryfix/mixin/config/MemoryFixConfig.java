package com.arzh.vexor.memoryfix.mixin.config;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

public final class MemoryFixConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(MemoryFixConfig.class);

    public static final Option NEIGHBOR_LOOKUP;
    public static final Option PROPERTY_MAP;
    public static final Option PREDICATES;
    public static final Option MRL_CACHE;
    public static final Option DEDUP_MULTIPART;
    public static final Option DEDUP_BLOCKSTATE_CACHE;
    public static final Option DEDUP_QUADS;
    public static final Option COMPACT_FAST_MAP;
    public static final Option POPULATE_NEIGHBOR_TABLE;
    public static final Option THREADING_DETECTOR;
    public static final Option MODEL_SIDES;
    public static final Option DATACOMPONENTS;

    static {
        ConfigBuilder builder = new ConfigBuilder();
        NEIGHBOR_LOOKUP = builder.createOption("replaceNeighborLookup",
                "Replace the blockstate neighbor table");
        PROPERTY_MAP = builder.createOption("replacePropertyMap",
                "Do not store the properties of a state explicitly and read them"
                        + "from the replace neighbor table instead. Requires "
                        + NEIGHBOR_LOOKUP.getName() + " to be enabled",
                NEIGHBOR_LOOKUP);
        PREDICATES = builder.createOption("cacheMultipartPredicates",
                "Cache the predicate instances used in multipart models");
        MRL_CACHE = builder.createOption("modelResourceLocations",
                "Avoid creation of new strings when creating ModelResourceLocations");
        DEDUP_MULTIPART = builder.createOption("multipartDeduplication",
                "Do not create a new MultipartBakedModel instance for each block state using the same multipart"
                        + "model. Requires " + PREDICATES.getName() + " to be enabled",
                PREDICATES);
        DEDUP_BLOCKSTATE_CACHE = builder.createOption("blockstateCacheDeduplication",
                "Deduplicate cached data for blockstates, most importantly collision and render shapes");
        DEDUP_QUADS = builder.createOption("bakedQuadDeduplication",
                "Deduplicate vertex data of baked quads in the basic model implementations");
        MODEL_SIDES = builder.createOption("modelSides",
                "Use smaller data structures for \"simple\" models, especially models with few side-specific faces");
        DATACOMPONENTS = builder.createOption("dataComponentPatch",
                "Save memory overhead from empty data component maps/patched");
        THREADING_DETECTOR = builder.createOptInOption("useSmallThreadingDetector",
                "Replace objects used to detect multi-threaded access to chunks by a much smaller field. This option"
                        + " is disabled by default due to very rare and very hard-to-reproduce crashes, use at your own"
                        + " risk!");
        COMPACT_FAST_MAP = builder.createOptInOption("compactFastMap",
                "Use a slightly more compact, but also slightly slower representation for block states");
        POPULATE_NEIGHBOR_TABLE = builder.createOptInOption("populateNeighborTable",
                "Populate the neighbor table used by vanilla. Enabling this slightly increases memory usage, but"
                        + " can help with issues in the rare case where mods access it directly.");
        builder.finish();
    }

    private MemoryFixConfig() {
    }

    public static class ConfigBuilder {
        private final List<Option> options = new ArrayList<>();

        public Option createOption(String name, String comment, Option... dependencies) {
            return register(new Option(name, comment, true, dependencies));
        }

        public Option createOptInOption(String name, String comment, Option... dependencies) {
            return register(new Option(name, comment, false, dependencies));
        }

        private Option register(Option option) {
            options.add(option);
            return option;
        }

        private void finish() {
            IPlatformConfigHooks hooks = IPlatformConfigHooks.loadHooks();
            try {
                hooks.readAndUpdateConfig(options);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            Set<String> known = new HashSet<>();
            for (Option option : options) {
                known.add(option.getName());
            }
            Set<String> forceDisabled = new HashSet<>();
            hooks.collectDisabledOverrides((disabledOption, modId) -> {
                if (known.contains(disabledOption)) {
                    LOGGER.warn("Mod {} disabled vexor option {}", modId, disabledOption);
                    forceDisabled.add(disabledOption);
                } else {
                    LOGGER.warn("Mod {} tried to disabled vexor option {}, which does not exist",
                            modId, disabledOption);
                }
            });
            for (Option option : options) {
                if (forceDisabled.contains(option.getName())) {
                    option.set(name -> false);
                }
            }
        }
    }

    public static class Option {
        private final String name;
        private final String comment;
        private final boolean defaultValue;
        private final List<Option> dependencies;
        @Nullable
        private Boolean value;

        public Option(String name, String comment, boolean defaultValue, Option... dependencies) {
            this.name = name;
            this.comment = comment;
            this.defaultValue = defaultValue;
            this.dependencies = Arrays.asList(dependencies);
        }

        public void set(Predicate<String> isEnabled) {
            boolean enabled = isEnabled.test(name);
            if (enabled) {
                for (Option dependency : dependencies) {
                    if (!isEnabled.test(dependency.getName())) {
                        throw new IllegalStateException(name
                                + " is enabled in the vexor config, but " + dependency.getName()
                                + " is not. This is not supported!");
                    }
                }
            }
            this.value = enabled;
        }

        public String getName() {
            return name;
        }

        public String getComment() {
            return comment;
        }

        public boolean isEnabled() {
            return value != null ? value : defaultValue;
        }

        public boolean getDefaultValue() {
            return defaultValue;
        }
    }
}
