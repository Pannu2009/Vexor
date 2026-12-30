package com.arzh.vexor.cullforge.api.config;

import org.jetbrains.annotations.ApiStatus;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public class ConfigAdditions {
    private static final Map<String, List<ConfigOption<?>>> OPTIONS_BY_GROUP = new LinkedHashMap<>();
    private static final Map<String, OptionOverride> OVERRIDES_BY_ID = new HashMap<>();
    private static final HashSet<String> SEPARATE_TAB_GROUPS = new HashSet<>();

    public static void addOption(String group, ConfigOption<?> option) {
        OPTIONS_BY_GROUP.computeIfAbsent(group, key -> new LinkedList<>()).add(option);
    }

    public static void disableOption(String id, String reason, BooleanSupplier canChange) {
        OVERRIDES_BY_ID.put(id, new OptionOverride(reason, canChange));
    }

    public static void useSeparateTab(String group) {
        SEPARATE_TAB_GROUPS.add(group);
    }

    public static void disableSeparateTab(String group) {
        SEPARATE_TAB_GROUPS.remove(group);
    }

    public static boolean isGroupSeparate(String group) {
        return SEPARATE_TAB_GROUPS.contains(group);
    }

    @ApiStatus.Internal
    public static Map<String, List<ConfigOption<?>>> getOptions() {
        return OPTIONS_BY_GROUP;
    }

    @ApiStatus.Internal
    public static Map<String, OptionOverride> getDisabledOptions() {
        return OVERRIDES_BY_ID;
    }
}
