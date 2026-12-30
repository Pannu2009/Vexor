package com.arzh.vexor.lightforge.common.util;

import com.arzh.vexor.lightforge.common.chunk.ExtendedChunk;
import com.arzh.vexor.lightforge.common.light.ForgeLightEngine;
import com.arzh.vexor.lightforge.common.light.SectionLightData;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

public final class SaveUtil {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LIGHT_VERSION = 9;
    private static final String BLOCKLIGHT_STATE_TAG = "lightforge.blocklight_state";
    private static final String SKYLIGHT_STATE_TAG = "lightforge.skylight_state";
    private static final String LIGHT_VERSION_TAG = "lightforge.light_version";

    private SaveUtil() {
    }

    public static int getLightVersion() {
        return LIGHT_VERSION;
    }

    public static void saveLightHook(Level world, ChunkAccess chunk, CompoundTag tag) {
        try {
            save(world, chunk, tag);
        } catch (Exception ex) {
            LOGGER.warn("Failed to inject light data into save data for chunk " + chunk.getPos()
                    + ", chunk light will be recalculated on its next load", ex);
        }
    }

    private static void save(Level world, ChunkAccess chunk, CompoundTag tag) {
        ExtendedChunk extended = (ExtendedChunk) chunk;
        SectionLightData[] blockNibbles = extended.getBlockNibbles();
        SectionLightData[] skyNibbles = extended.getSkyNibbles();
        int minLightSection = WorldUtil.getMinLightSection(world);

        Map<Integer, CompoundTag> sectionsByY = new HashMap<>();
        ListTag sections = tag.getList("sections", Tag.TAG_COMPOUND);
        for (int i = 0; i < sections.size(); ++i) {
            CompoundTag section = sections.getCompound(i);
            sectionsByY.put((int) section.getByte("Y"), section);
        }

        boolean wroteAny = false;
        int count = Math.max(blockNibbles == null ? 0 : blockNibbles.length,
                skyNibbles == null ? 0 : skyNibbles.length);
        for (int i = 0; i < count; ++i) {
            int sectionY = minLightSection + i;
            SectionLightData.SaveState block = blockNibbles == null || blockNibbles[i] == null
                    ? null : blockNibbles[i].getSaveState();
            SectionLightData.SaveState sky = skyNibbles == null || skyNibbles[i] == null
                    ? null : skyNibbles[i].getSaveState();
            boolean hasBlock = block != null && block.data != null;
            boolean hasSky = sky != null && sky.data != null;
            CompoundTag section = sectionsByY.get(sectionY);
            if (!hasBlock && !hasSky) {
                if (section != null) {
                    section.remove("BlockLight");
                    section.remove("SkyLight");
                    section.remove(BLOCKLIGHT_STATE_TAG);
                    section.remove(SKYLIGHT_STATE_TAG);
                }
                continue;
            }
            if (section == null) {
                section = new CompoundTag();
                section.putByte("Y", (byte) sectionY);
                sections.add(section);
                sectionsByY.put(sectionY, section);
            }
            if (hasBlock) {
                section.putByteArray("BlockLight", block.data);
                section.putInt(BLOCKLIGHT_STATE_TAG, block.state);
            } else {
                section.remove("BlockLight");
                section.remove(BLOCKLIGHT_STATE_TAG);
            }
            if (hasSky) {
                section.putByteArray("SkyLight", sky.data);
                section.putInt(SKYLIGHT_STATE_TAG, sky.state);
            } else {
                section.remove("SkyLight");
                section.remove(SKYLIGHT_STATE_TAG);
            }
            wroteAny = true;
        }
        tag.put("sections", sections);
        tag.putBoolean("isLightOn", false);
        if (wroteAny && chunk.isLightCorrect()) {
            tag.putInt(LIGHT_VERSION_TAG, LIGHT_VERSION);
        } else {
            tag.remove(LIGHT_VERSION_TAG);
        }
    }

    public static void loadLightHook(Level world, ChunkPos pos, CompoundTag tag, ChunkAccess into) {
        try {
            load(world, pos, tag, into);
        } catch (Exception ex) {
            LOGGER.warn("Failed to load light for chunk " + pos + ", light will be recalculated", ex);
            into.setLightCorrect(false);
        }
    }

    private static void load(Level world, ChunkPos pos, CompoundTag tag, ChunkAccess into) {
        ExtendedChunk extended = (ExtendedChunk) into;
        int totalLightSections = WorldUtil.getTotalLightSections(world);
        int minLightSection = WorldUtil.getMinLightSection(world);
        SectionLightData[] blockNibbles = new SectionLightData[totalLightSections];
        SectionLightData[] skyNibbles = new SectionLightData[totalLightSections];
        for (int i = 0; i < totalLightSections; ++i) {
            blockNibbles[i] = new SectionLightData();
            skyNibbles[i] = new SectionLightData();
        }

        boolean usable = tag.contains("isLightOn")
                && tag.getInt(LIGHT_VERSION_TAG) == LIGHT_VERSION;
        ChunkStatus status = ChunkStatus.byName(tag.getString("Status"));
        if (usable && status != null && status.isOrAfter(ChunkStatus.LIGHT)) {
            ListTag sections = tag.getList("sections", Tag.TAG_COMPOUND);
            for (int i = 0; i < sections.size(); ++i) {
                CompoundTag section = sections.getCompound(i);
                int index = section.getByte("Y") - minLightSection;
                if (index < 0 || index >= totalLightSections) {
                    continue;
                }
                if (section.contains("BlockLight", Tag.TAG_BYTE_ARRAY)) {
                    blockNibbles[index] = new SectionLightData(
                            section.getByteArray("BlockLight").clone(),
                            section.getInt(BLOCKLIGHT_STATE_TAG));
                }
                if (section.contains("SkyLight", Tag.TAG_BYTE_ARRAY)) {
                    skyNibbles[index] = new SectionLightData(
                            section.getByteArray("SkyLight").clone(),
                            section.getInt(SKYLIGHT_STATE_TAG));
                }
            }
            into.setLightCorrect(true);
        } else {
            into.setLightCorrect(false);
        }

        extended.setBlockNibbles(blockNibbles);
        extended.setSkyNibbles(skyNibbles);
        extended.setBlockEmptinessMap(ForgeLightEngine.emptinessMapFor(into, world));
        extended.setSkyEmptinessMap(ForgeLightEngine.emptinessMapFor(into, world));
    }
}
