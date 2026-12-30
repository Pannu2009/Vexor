package com.arzh.vexor.cullforge.config.option;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

public enum LeavesCullingMode {
    DEFAULT("options.gamma.default"),
    FAST("options.clouds.fast"),
    STATE("vexor.culling.config.options.blockstate"),
    CHECK("vexor.culling.config.options.check"),
    GAP("vexor.culling.config.options.gap", true),
    DEPTH("vexor.culling.config.options.depth", true),
    RANDOM("vexor.culling.config.options.random", true),
    VERTICAL("vexor.culling.config.options.vertical");

    private final String key;
    private final boolean amount;

    LeavesCullingMode(String key) {
        this(key, false);
    }

    LeavesCullingMode(String key, boolean amount) {
        this.key = key;
        this.amount = amount;
    }

    public Component getText() {
        return Component.translatable(key);
    }

    public @NotNull String getKey() {
        return key;
    }

    public boolean hasAmount() {
        return amount;
    }

    public static Component[] getLocalizedNames() {
        return Arrays.stream(values()).map(LeavesCullingMode::getText).toArray(Component[]::new);
    }
}
