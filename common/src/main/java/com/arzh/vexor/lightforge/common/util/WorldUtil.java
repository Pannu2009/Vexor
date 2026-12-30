package com.arzh.vexor.lightforge.common.util;

import net.minecraft.world.level.LevelHeightAccessor;

public final class WorldUtil {

    private WorldUtil() {
    }

    public static int getMinSection(LevelHeightAccessor world) {
        return world.getMinSection();
    }

    public static int getMaxSection(LevelHeightAccessor world) {
        return world.getMaxSection() - 1;
    }

    public static int getMinLightSection(LevelHeightAccessor world) {
        return getMinSection(world) - 1;
    }

    public static int getMaxLightSection(LevelHeightAccessor world) {
        return getMaxSection(world) + 1;
    }

    public static int getTotalSections(LevelHeightAccessor world) {
        return getMaxSection(world) - getMinSection(world) + 1;
    }

    public static int getTotalLightSections(LevelHeightAccessor world) {
        return getTotalSections(world) + 2;
    }

    public static int getMinBlockY(LevelHeightAccessor world) {
        return world.getMinBuildHeight();
    }

    public static int getMaxBlockY(LevelHeightAccessor world) {
        return world.getMaxBuildHeight() - 1;
    }
}
