package com.arzh.vexor.feature.xp;

import com.arzh.vexor.config.VexorConfig;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

/**
 * Server-side XP orb merging. Runs on the level tick, at most once per
 * second per level, with bounded scan/merge counts for low-end hardware.
 * Total XP is preserved exactly (see {@link XpMergeLogic}); pickup and
 * Mending work as vanilla because the merged orb is an ordinary orb carrying
 * the summed value. The replacement orb is spawned before the originals are
 * discarded, so a failed spawn loses nothing.
 */
public final class XpOrbMerger {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int INTERVAL_TICKS = 20;
    private static final int MAX_ORBS_SCANNED = 512;
    private static final int MAX_GROUPS_PER_RUN = 64;
    private static final int MIN_ORB_AGE_TICKS = 10;
    private static boolean errorLogged;

    private XpOrbMerger() {}

    public static void onLevelTick(LevelTickEvent.Post event) {
        try {
            if (!VexorConfig.moduleAllowed("xp-orb-merge") || !VexorConfig.mergeXpOrbs) return;
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (level.getGameTime() % INTERVAL_TICKS != 0) return;

            List<ExperienceOrb> orbs = new ArrayList<>();
            for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                if (e instanceof ExperienceOrb orb && !orb.isRemoved()
                        && orb.tickCount > MIN_ORB_AGE_TICKS && orb.getValue() > 0) {
                    orbs.add(orb);
                    if (orbs.size() >= MAX_ORBS_SCANNED) break;
                }
            }
            if (orbs.size() < 2) return;

            List<XpMergeLogic.Orb> data = new ArrayList<>(orbs.size());
            for (int i = 0; i < orbs.size(); i++) {
                ExperienceOrb o = orbs.get(i);
                data.add(new XpMergeLogic.Orb(i, o.getX(), o.getY(), o.getZ(), o.getValue()));
            }
            List<XpMergeLogic.Group> groups = XpMergeLogic.plan(
                    data, VexorConfig.xpMergeRadius, VexorConfig.xpMaxValue, MAX_GROUPS_PER_RUN);
            for (XpMergeLogic.Group g : groups) {
                ExperienceOrb merged = new ExperienceOrb(level, g.x(), g.y(), g.z(), g.totalValue());
                merged.setDeltaMovement(Vec3.ZERO);
                if (!level.addFreshEntity(merged)) continue; // keep originals
                for (int idx : g.memberIndexes()) orbs.get(idx).discard();
            }
        } catch (RuntimeException | LinkageError e) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.warn("VEXOR XP orb merging hit an error; orbs left as vanilla", e);
            }
        }
    }
}
