package com.arzh.vexor.dynamicfix.core.config;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.IgnoreOutsideDev;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Multimap;
import com.google.common.collect.Multimaps;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.apache.commons.lang3.SystemUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.Mixin;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Early configuration, resolved before any mixin is applied.
 *
 * <p>The mixin config is scanned with ASM (never by loading the classes) to
 * discover which option groups exist and which mixins are permanently off:
 * a required mod is missing, the mixin is client-only on a server, it is
 * dev-only outside a dev environment, or it needs a stability level above
 * the configured one. On top of the discovered groups sit built-in defaults,
 * mod-compatibility overrides, then user settings from the config file, a
 * global properties file, and JVM properties, in that order.
 */
public class DynamicFixEarlyConfig {
    private static final Logger LOGGER = LogManager.getLogger("VexorConfig");
    private static final boolean ALLOW_OVERRIDE_OVERRIDES =
            Boolean.getBoolean("vexor.fixes.unsupported.allowOverriding");
    private static final Pattern PLATFORM_SEGMENT = Pattern.compile("(neoforge|fabric|common)\\.");
    private static final String MIXIN_PACKAGE_PREFIX = "com.arzh.vexor.dynamicfix.mixin.";

    private static final String DESC_MIXIN = Type.getDescriptor(Mixin.class);
    private static final String DESC_CLIENT_ONLY = Type.getDescriptor(ClientOnlyMixin.class);
    private static final String DESC_REQUIRES_MOD = Type.getDescriptor(RequiresMod.class);
    private static final String DESC_DEV_ONLY = Type.getDescriptor(IgnoreOutsideDev.class);
    private static final String DESC_FEATURE_LEVEL = Type.getDescriptor(RequiresFeatureLevel.class);

    public static final boolean OPTIFINE_PRESENT = detectOptifine();
    public static boolean isFabric = resourcePresent("dynamicfix-fabric.mixins.json");
    private static final boolean IS_DEV_ENV = DynamicFixPlatformHooks.INSTANCE.isDevEnv();

    /** Groups whose default differs from plain enabled. */
    private static final ImmutableMap<String, Boolean> DEFAULT_OVERRIDES = buildDefaultOverrides();

    /**
     * Mod-compatibility rules: each row is an option group followed by the
     * mod ids whose presence forces it off. The fabric-only row is appended
     * separately in the constructor.
     */
    private static final String[][] COMPAT_DISABLES = {
            {"mixin.perf.thread_priorities", "smoothboot", "threadtweak"},
            {"mixin.perf.boost_worker_count", "smoothboot", "threadtweak"},
            {"mixin.perf.compress_biome_container", "chocolate", "betterendforge", "skyblockbuilder", "modern_beta", "worldedit"},
            {"mixin.bugfix.mc218112", "performant"},
            {"mixin.bugfix.remove_block_chunkloading", "performant"},
            {"mixin.bugfix.paper_chunk_patches", "c2me"},
            {"mixin.bugfix.preserve_early_window_pos", "better_loading_screen"},
            {"mixin.perf.dynamic_dfu", "litematica"},
            {"mixin.perf.cache_strongholds", "littletiles"},
            {"mixin.perf.cache_strongholds", "littletiles"},
            {"mixin.perf.deduplicate_wall_shapes", "dashloader"},
            {"mixin.perf.nbt_memory_usage", "c2me"},
            {"mixin.bugfix.item_cache_flag", "vexor", "canary", "radium"},
            // Tick optimisation overwrites the same temperature method; two overwrites cannot both apply.
            {"mixin.perf.remove_biome_temperature_cache", "vexor", "canary", "radium"},
            {"mixin.bugfix.chunk_deadlock", "c2me", "dimthread"},
            {"mixin.perf.release_protochunks", "c2me", "moonrise"},
            {"mixin.launch.class_search_cache", "optifine"},
            {"mixin.perf.faster_texture_stitching", "optifine"},
            {"mixin.bugfix.entity_pose_stack", "optifine"},
            {"mixin.perf.datapack_reload_exceptions", "cyanide"},
            {"mixin.bugfix.buffer_builder_leak", "isometric-renders", "witherstormmod"},
            {"mixin.feature.remove_chat_signing", "nochatreports"},
            {"mixin.perf.faster_texture_loading", "stitch", "optifine", "changed"},
            {"mixin.perf.faster_ingredients", "vmp", "prefab"},
            {"mixin.perf.smart_ingredient_sync", "crafttweaker"},
    };

    private final File configFile;
    private final Map<String, Option<?>> options = new HashMap<>();
    private final Multimap<String, Option<?>> optionsByCategory = HashMultimap.create();
    private final Set<String> discoveredGroups = new ObjectOpenHashSet<>();
    private final Map<String, String> permanentlyDisabled = new Object2ObjectOpenHashMap<>();
    private final Map<String, FeatureLevel> stabilityRequirements = new Object2ObjectOpenHashMap<>();
    private final Map<String, PackageConstraints> packageConstraints = new HashMap<>();

    private DynamicFixEarlyConfig(File file) {
        this.configFile = file;
        OptionCategories.load();
        discoverMixinGroups();
        registerOptions();
        linkParents();
        addMixinRule("launch.class_search_cache", true);
        applyCompatRules();
        checkBlockstateCacheRebuilds();
        checkModelDataManager();
    }

    // ------------------------------------------------------------ static bits

    private static boolean detectOptifine() {
        try {
            Class.forName("optifine.OptiFineTransformationService");
            return true;
        } catch (Throwable absent) {
            return false;
        }
    }

    private static boolean resourcePresent(String name) {
        return DynamicFixEarlyConfig.class.getClassLoader().getResourceAsStream(name) != null;
    }

    private static boolean modPresent(String modId) {
        return modId.equals("optifine")
                ? OPTIFINE_PRESENT
                : DynamicFixPlatformHooks.INSTANCE.modPresent(modId);
    }

    /** A requirement written as "!modid" is satisfied by the mod being absent. */
    private static boolean requirementMet(String requiredModId) {
        return requiredModId.startsWith("!")
                ? !modPresent(requiredModId.substring(1))
                : modPresent(requiredModId);
    }

    /** Strips the platform segment (common./neoforge./fabric.) from a mixin name. */
    public static String sanitize(String mixinClassName) {
        return PLATFORM_SEGMENT.matcher(mixinClassName).replaceFirst("");
    }

    private static ImmutableMap<String, Boolean> buildDefaultOverrides() {
        ImmutableMap.Builder<String, Boolean> defaults = ImmutableMap.builder();
        String[] offByDefault = {
                "mixin.perf.dynamic_resources",
                "mixin.feature.direct_stack_trace",
                "mixin.feature.stalled_chunk_load_detection",
                "mixin.bugfix.restore_old_dragon_movement",
                "mixin.feature.cause_lag_by_disabling_threads",
                "mixin.bugfix.missing_block_entities",
                "mixin.feature.blockentity_incorrect_thread",
                "mixin.perf.clear_mixin_classinfo",
                "mixin.perf.deduplicate_climate_parameters",
                "mixin.bugfix.packet_leak",
                "mixin.perf.deduplicate_location",
                "mixin.perf.dynamic_entity_renderers",
                "mixin.feature.spam_thread_dump",
                "mixin.feature.remove_chat_signing",
                "mixin.bugfix.skip_redundant_saves",
                "mixin.feature.warn_missing_perf_mods",
                "mixin.feature.spark_profile_launch",
                "mixin.feature.spark_profile_world_join",
        };
        for (String group : offByDefault) {
            defaults.put(group, false);
        }
        defaults.put("mixin.feature.integrated_server_watchdog", true);
        defaults.put("mixin.perf.faster_item_rendering", true);
        defaults.put("mixin.feature.snapshot_easter_egg", true);
        defaults.put("mixin.feature.log_stdout_in_log_files", true);
        defaults.put("mixin.devenv", IS_DEV_ENV);
        if (!isFabric) {
            defaults.put("mixin.bugfix.fix_config_crashes", true);
            defaults.put("mixin.feature.registry_event_progress", true);
        }
        return defaults.build();
    }

    // ------------------------------------------------------------- discovery

    /** Constraints inherited from a package-info, if any. */
    private static final class PackageConstraints {
        String requiredModId;
        FeatureLevel requiredLevel;
    }

    /** What the scan learned about one mixin class. */
    private static final class MixinFacts {
        boolean isMixin;
        boolean clientOnly;
        boolean devOnly;
        boolean requiredModPresent = true;
        String requiredModId = "";
        FeatureLevel requiredLevel = FeatureLevel.GA;
    }

    public Map<String, String> getPermanentlyDisabledMixins() {
        return permanentlyDisabled;
    }

    private void discoverMixinGroups() {
        for (String mixinPath : listMixinClassPaths()) {
            if (!scanMixinClass(mixinPath)) {
                break;
            }
        }
    }

    private List<String> listMixinClassPaths() {
        List<String> paths = new ArrayList<>();
        InputStream stream = getClass().getClassLoader().getResourceAsStream("vexor-fixes.mixins.json");
        if (stream == null) {
            return paths;
        }
        try (Reader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            JsonObject config = (JsonObject) new JsonParser().parse(reader);
            String packagePath = config.get("package").getAsString().replace('.', '/');
            for (String section : new String[]{"mixins", "client"}) {
                JsonArray entries = config.getAsJsonArray(section);
                if (entries == null) {
                    continue;
                }
                for (JsonElement entry : entries) {
                    paths.add(packagePath + "/" + entry.getAsString().replace('.', '/') + ".class");
                }
            }
        } catch (IOException | JsonParseException failure) {
            LOGGER.error("Error loading config vexor-fixes.mixins.json", failure);
        }
        return paths;
    }

    /** Returns false when scanning must stop entirely (no annotations at all). */
    private boolean scanMixinClass(String mixinPath) {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(mixinPath)) {
            ClassNode node = readClass(stream);
            if (node.invisibleAnnotations == null) {
                return false;
            }
            MixinFacts facts = readAnnotations(node.invisibleAnnotations);
            mergePackageConstraints(mixinPath, facts);
            if (facts.isMixin && (!facts.devOnly || DynamicFixPlatformHooks.INSTANCE.isDevEnv())) {
                recordMixin(node, facts);
            }
        } catch (IOException failure) {
            LOGGER.error("Error scanning file " + mixinPath, failure);
        }
        return true;
    }

    private static ClassNode readClass(InputStream stream) throws IOException {
        ClassNode node = new ClassNode();
        new ClassReader(stream).accept(node,
                ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return node;
    }

    private MixinFacts readAnnotations(List<AnnotationNode> annotations) {
        MixinFacts facts = new MixinFacts();
        for (AnnotationNode annotation : annotations) {
            if (DESC_MIXIN.equals(annotation.desc)) {
                facts.isMixin = true;
            } else if (DESC_CLIENT_ONLY.equals(annotation.desc)) {
                facts.clientOnly = true;
            } else if (DESC_DEV_ONLY.equals(annotation.desc)) {
                facts.devOnly = true;
            } else if (DESC_REQUIRES_MOD.equals(annotation.desc)) {
                String modId = annotationValue(annotation, "value");
                if (modId != null) {
                    facts.requiredModPresent = requirementMet(modId);
                    facts.requiredModId = modId;
                }
            } else if (DESC_FEATURE_LEVEL.equals(annotation.desc)) {
                facts.requiredLevel = enumAnnotationValue(annotation);
            }
        }
        return facts;
    }

    /** Folds in constraints from each ancestor package-info below the mixin root. */
    private void mergePackageConstraints(String mixinPath, MixinFacts facts) {
        String packagePath = mixinPath.substring(0, mixinPath.lastIndexOf('/'));
        int rootEnd = packagePath.indexOf("/mixin");
        if (rootEnd < 0) {
            return;
        }
        String current = packagePath.substring(0, rootEnd + "/mixin".length());
        while (current.length() < packagePath.length()) {
            int nextSlash = packagePath.indexOf('/', current.length() + 1);
            current = nextSlash == -1 ? packagePath : packagePath.substring(0, nextSlash);
            PackageConstraints constraints = packageConstraints.computeIfAbsent(
                    current, DynamicFixEarlyConfig::loadPackageConstraints);
            if (facts.requiredModPresent && constraints.requiredModId != null
                    && !requirementMet(constraints.requiredModId)) {
                facts.requiredModPresent = false;
                facts.requiredModId = constraints.requiredModId;
            }
            if (constraints.requiredLevel != null
                    && constraints.requiredLevel.ordinal() > facts.requiredLevel.ordinal()) {
                facts.requiredLevel = constraints.requiredLevel;
            }
        }
    }

    private static PackageConstraints loadPackageConstraints(String packagePath) {
        String classPath = packagePath + "/package-info.class";
        PackageConstraints constraints = new PackageConstraints();
        try (InputStream stream =
                     DynamicFixEarlyConfig.class.getClassLoader().getResourceAsStream(classPath)) {
            if (stream == null) {
                return constraints;
            }
            ClassNode node = readClass(stream);
            List<AnnotationNode> annotations = new ArrayList<>();
            if (node.invisibleAnnotations != null) {
                annotations.addAll(node.invisibleAnnotations);
            }
            if (node.visibleAnnotations != null) {
                annotations.addAll(node.visibleAnnotations);
            }
            for (AnnotationNode annotation : annotations) {
                if (DESC_REQUIRES_MOD.equals(annotation.desc)) {
                    constraints.requiredModId = annotationValue(annotation, "value");
                } else if (DESC_FEATURE_LEVEL.equals(annotation.desc)) {
                    constraints.requiredLevel = enumAnnotationValue(annotation);
                }
            }
        } catch (IOException failure) {
            LOGGER.error("Error scanning package-info " + classPath, failure);
        }
        return constraints;
    }

    private void recordMixin(ClassNode node, MixinFacts facts) {
        String mixinName = sanitize(node.name.replace('/', '.')).replace(MIXIN_PACKAGE_PREFIX, "");
        if (!facts.requiredModPresent) {
            permanentlyDisabled.put(mixinName, facts.requiredModId);
        } else if (facts.clientOnly && !DynamicFixPlatformHooks.INSTANCE.isClient()) {
            permanentlyDisabled.put(mixinName, "[not client]");
        }
        if (facts.requiredLevel != FeatureLevel.GA) {
            stabilityRequirements.put(mixinName, facts.requiredLevel);
        }
        discoveredGroups.add("mixin." + mixinName.substring(0, mixinName.lastIndexOf('.')));
    }

    @SuppressWarnings("unchecked")
    private static <T> T annotationValue(AnnotationNode annotation, String key) {
        if (annotation.values == null) {
            return null;
        }
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (annotation.values.get(i).equals(key)) {
                return (T) annotation.values.get(i + 1);
            }
        }
        return null;
    }

    private static FeatureLevel enumAnnotationValue(AnnotationNode annotation) {
        // ASM represents enum annotation values as {typeDescriptor, constantName}.
        String[] pair = annotationValue(annotation, "value");
        return FeatureLevel.valueOf(pair[1]);
    }

    // ------------------------------------------------------------ registration

    private void registerOptions() {
        discoveredGroups.addAll(DEFAULT_OVERRIDES.keySet());
        for (String group : discoveredGroups) {
            boolean enabledByDefault = DEFAULT_OVERRIDES.getOrDefault(group, true);
            Option<Boolean> option = new Option<>(group, OptionType.BOOLEAN, enabledByDefault, false);
            options.putIfAbsent(group, option);
            optionsByCategory.put(OptionCategories.getCategoryForOption(group), option);
        }
        options.putIfAbsent(BuiltInOptions.STABILITY_LEVEL,
                new Option<>(BuiltInOptions.STABILITY_LEVEL,
                        OptionType.enumType(FeatureLevel.class), FeatureLevel.GA, false));
    }

    private void linkParents() {
        for (Map.Entry<String, Option<?>> entry : options.entrySet()) {
            int split = entry.getKey().lastIndexOf('.');
            if (split <= 0) {
                continue;
            }
            Option<?> parent = options.get(entry.getKey().substring(0, split));
            if (parent != null) {
                entry.getValue().setParent(parent);
            }
        }
    }

    private void addMixinRule(String mixin, boolean enabled) {
        String name = "mixin." + mixin;
        if (options.putIfAbsent(name, new Option<>(name, OptionType.BOOLEAN, enabled, false)) != null) {
            throw new IllegalStateException("Mixin rule already defined: " + mixin);
        }
    }

    private void applyCompatRules() {
        for (String[] rule : COMPAT_DISABLES) {
            disableIfModPresent(rule[0], List.of(rule).subList(1, rule.length));
        }
        if (isFabric) {
            disableIfModPresent("mixin.bugfix.packet_leak", List.of("memoryleakfix"));
        }
    }

    private void disableIfModPresent(String group, List<String> modIds) {
        for (String modId : modIds) {
            if (!DynamicFixPlatformHooks.INSTANCE.isEarlyLoadingNormally() || modPresent(modId)) {
                Option<?> option = options.get(group);
                if (option != null) {
                    option.asBoolean().addModOverride(false, modId);
                }
            }
        }
    }

    private void checkBlockstateCacheRebuilds() {
        if (!DynamicFixPlatformHooks.INSTANCE.isDevEnv()) {
            return;
        }
        try {
            URL levelClass = isFabric
                    ? getClass().getResource("/net/minecraft/world/level/Level.class")
                    : getClass().getClassLoader().getResource("/net/minecraft/world/level/Level.class");
            if (levelClass == null) {
                LOGGER.warn("We are in a non-Mojmap dev environment. Disabling blockstate cache patch");
                options.get("mixin.perf.reduce_blockstate_cache_rebuilds")
                        .asBoolean().addModOverride(false, "[not mojmap]");
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
        }
    }

    private void checkModelDataManager() {
        if (isFabric || !modPresent("rubidium") || modPresent("embeddium")) {
            return;
        }
        Option<?> option = options.get("mixin.bugfix.model_data_manager_cme");
        if (option != null) {
            LOGGER.warn("ModelDataManager bugfixes have been disabled to prevent broken rendering "
                    + "with Rubidium installed. Please remove Rubidium.");
            option.asBoolean().addModOverride(false, "rubidium");
        }
    }

    // ---------------------------------------------------------------- loading

    public static DynamicFixEarlyConfig load(File file) {
        DynamicFixEarlyConfig config = new DynamicFixEarlyConfig(file);
        if (Boolean.getBoolean("vexor.fixes.ignoreConfigForTesting")) {
            return config;
        }
        if (file.exists()) {
            Properties props = new Properties();
            try (FileInputStream input = new FileInputStream(file)) {
                props.load(input);
            } catch (IOException failure) {
                throw new RuntimeException("Could not load config file", failure);
            }
            config.readProperties(props);
        }
        try {
            config.save();
        } catch (IOException failure) {
            LOGGER.warn("Could not write configuration file", failure);
        }
        config.readGlobalProperties();
        config.readJVMProperties();
        config.finalizeLoad();
        return config;
    }

    public void finalizeLoad() {
        FeatureLevel configured = getOptionValue(BuiltInOptions.STABILITY_LEVEL, FeatureLevel.class);
        stabilityRequirements.forEach((mixin, required) -> {
            if (!configured.isAtLeast(required)) {
                permanentlyDisabled.put(mixin, "[feature level: requires " + required + "]");
            }
        });
    }

    private void readProperties(Properties props) {
        if (ALLOW_OVERRIDE_OVERRIDES) {
            LOGGER.fatal("JVM argument given to override mod overrides. Issues opened with this option "
                    + "present will be ignored unless they can be reproduced without.");
        }
        for (Map.Entry<Object, Object> entry : props.entrySet()) {
            String key = (String) entry.getKey();
            String value = (String) entry.getValue();
            Option<?> option = options.get(key);
            if (option == null) {
                LOGGER.warn("No configuration key exists with name '{}', ignoring", key);
            } else if (!ALLOW_OVERRIDE_OVERRIDES && option.isModDefined()) {
                LOGGER.warn("Option '{}' already disabled by a mod. Ignoring user configuration", key);
            } else {
                try {
                    option.setFromString(value, true);
                } catch (RuntimeException failure) {
                    LOGGER.warn("Invalid value '{}' encountered for configuration key '{}', ignoring",
                            value, key);
                }
            }
        }
    }

    private void readGlobalProperties() {
        try {
            Path globalFile = minecraftFolder().resolve("global")
                    .resolve("vexor-fixes-global-mixins.properties");
            if (!Files.exists(globalFile)) {
                return;
            }
            Properties properties = new Properties();
            try (InputStream input = Files.newInputStream(globalFile)) {
                properties.load(input);
            }
            if (!properties.isEmpty()) {
                String summary = properties.entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue())
                        .collect(Collectors.joining(", "));
                LOGGER.info("Global properties specified: [{}]", summary);
                readProperties(properties);
            }
        } catch (Exception failure) {
            LOGGER.error("Error reading global properties file", failure);
        }
    }

    private static Path minecraftFolder() {
        if (SystemUtils.IS_OS_MAC) {
            return Paths.get(System.getProperty("user.home"), "Library", "Application Support", "minecraft");
        }
        if (SystemUtils.IS_OS_WINDOWS) {
            return Paths.get(System.getenv("APPDATA"), ".minecraft");
        }
        return Paths.get(System.getProperty("user.home"), ".minecraft");
    }

    private void readJVMProperties() {
        for (String key : options.keySet()) {
            String value = System.getProperty("vexor.fixes.config." + key);
            if (value == null || value.isEmpty()) {
                continue;
            }
            try {
                options.get(key).setFromString(value, true);
                DynamicFixMixinPlugin.instance.logger.info(
                        "Configured {} to '{}' via JVM property.", key, value);
            } catch (RuntimeException failure) {
                DynamicFixMixinPlugin.instance.logger.warn(
                        "Invalid value '{}' for JVM property '{}', ignoring", value, key);
            }
        }
    }

    // ---------------------------------------------------------------- queries

    /**
     * The most specific option covering a mixin, walking from the outermost
     * package segment inwards; a disabled group short-circuits the walk.
     */
    public Option<?> getEffectiveOptionForMixin(String mixinClassName) {
        Option<?> rule = null;
        int segmentStart = 0;
        int segmentEnd;
        while ((segmentEnd = mixinClassName.indexOf('.', segmentStart)) != -1) {
            Option<?> candidate = options.get("mixin." + mixinClassName.substring(0, segmentEnd));
            if (candidate != null) {
                rule = candidate;
                if (!rule.asBoolean().getValue()) {
                    return rule;
                }
            }
            segmentStart = segmentEnd + 1;
        }
        return rule;
    }

    public int getOptionCount() {
        return options.size();
    }

    public int getOptionOverrideCount() {
        return (int) options.values().stream().filter(Option::isOverridden).count();
    }

    public Map<String, Option<?>> getOptionMap() {
        return Collections.unmodifiableMap(options);
    }

    public Multimap<String, Option<?>> getOptionCategoryMap() {
        return Multimaps.unmodifiableMultimap(optionsByCategory);
    }

    public <T> T getOptionValue(String optionName, Class<T> type) {
        Option<?> option = options.get(optionName);
        if (option == null) {
            throw new IllegalStateException(
                    "Attempting to read option '" + optionName + "' that is not registered!");
        }
        return option.asType(type).getValue();
    }

    // ----------------------------------------------------------------- saving

    public void save() throws IOException {
        File parent = configFile.getParentFile();
        if (!parent.exists()) {
            if (!parent.mkdirs()) {
                throw new IOException("Could not create parent directories");
            }
        } else if (!parent.isDirectory()) {
            throw new IOException("The parent file is not a directory");
        }

        List<String> keys = options.keySet().stream()
                .filter(key -> !key.equals("mixin.core"))
                .sorted()
                .collect(Collectors.toList());
        try (Writer writer = new FileWriter(configFile)) {
            writer.write(CONFIG_HEADER);
            for (String key : keys) {
                writer.write("#  " + key + describeOption(key) + "\n");
            }
            writer.write("#\n# User overrides go here.\n");
            for (String key : keys) {
                Option<?> option = options.get(key);
                if (option.isUserDefined()) {
                    writer.write(key + "=" + option.getSerializedValue() + "\n");
                }
            }
        }
    }

    private String describeOption(String key) {
        Option<?> option = options.get(key);
        if (option == null) {
            return "";
        }
        if (option.isUserDefined()) {
            return "=" + DEFAULT_OVERRIDES.getOrDefault(key, true) + " # (default)";
        }
        return "=" + option.getSerializedValue() + " # "
                + (option.isModDefined() ? "(overridden for mod compat)" : "(default)");
    }

    private static final String CONFIG_HEADER = """
            # This is the configuration file for vexor.
            # In general, prefer using the config screen to editing this file. It can be accessed
            # via the standard mod menu on your respective mod loader. Changes will, however,
            # require restarting the game to take effect.
            #
            # The following options can be enabled or disabled if there is a compatibility issue.
            # Add a line with your option name and =true or =false at the bottom of the file to enable
            # or disable a rule. For example:
            #   mixin.perf.dynamic_resources=true
            # Do not include the #. You may reset to defaults by deleting this file.
            #
            # To enable features that are still in testing, add a line at the bottom setting the stability level:
            #   stability_level=BETA
            #
            # Available options:
            """;
}
