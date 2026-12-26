package com.arzh.vexor.feature.xp;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

/**
 * Server-side XP orb merging. Runs on the level tick, at most once per
 * second per level. Total XP is preserved exactly (see
 * {@link XpMergeLogic}); pickup and Mending work as vanilla because the
 * merged orb is an ordinary orb carrying the summed value.
 *
 * <p>Safety, in order: invalid orbs (value/count &lt;= 0, overflowing
 * total) are never touched; the entity scan is bounded per pass with a
 * rotating offset so orbs past the cap are reached on later passes; every
 * group member is revalidated (alive, same level, value/count unchanged,
 * total still exact) immediately before merging; the destination must not
 * be inside a full collision block and must have clear line-of-sight to
 * every member (no merging through walls); the replacement orb is spawned
 * and its count verified before any original is discarded, so a failed
 * spawn or unexpected count loses nothing.
 */
public final class XpOrbMerger {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int INTERVAL_TICKS = 20;
    /** Max entities examined per pass (not just orbs found). */
    private static final int MAX_ENTITIES_EXAMINED = 8192;
    private static final int MAX_ORBS_SCANNED = 512;
    private static final int MAX_GROUPS_PER_RUN = 64;
    private static final int MIN_ORB_AGE_TICKS = 10;
    private static boolean errorLogged;
    private static boolean accessorObserved;
    /** Rotating scan offset per level; weak keys so unloaded levels go away. */
    private static final Map<ServerLevel, Integer> scanOffsets = new WeakHashMap<>();

    private XpOrbMerger() {}

    /** Snapshot of one orb at plan time, for revalidation before merging. */
    private record OrbSnapshot(ExperienceOrb orb, int value, int count, int total) {}

    public static void onLevelTick(LevelTickEvent.Post event) {
        try {
            if (!VexorConfig.moduleAllowed("xp-orb-merge") || !VexorConfig.mergeXpOrbs) return;
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (level.getGameTime() % INTERVAL_TICKS != 0) return;

            int cap = Math.min(VexorConfig.xpMaxValue, 32767);
            List<OrbSnapshot> snapshots = scan(level, cap);
            if (snapshots.size() < 2) return;

            List<XpMergeLogic.Orb> data = new ArrayList<>(snapshots.size());
            for (int i = 0; i < snapshots.size(); i++) {
                OrbSnapshot s = snapshots.get(i);
                data.add(new XpMergeLogic.Orb(i, s.orb().getX(), s.orb().getY(),
                        s.orb().getZ(), s.total()));
            }
            List<XpMergeLogic.Group> groups = XpMergeLogic.plan(
                    data, VexorConfig.xpMergeRadius, cap, MAX_GROUPS_PER_RUN);
            for (XpMergeLogic.Group g : groups) {
                mergeGroup(level, snapshots, g, cap);
            }
        } catch (RuntimeException | LinkageError e) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.warn("VEXOR XP orb merging hit an error; orbs left as vanilla", e);
            }
        }
    }

    /**
     * Bounded rotating scan: examine at most {@link #MAX_ENTITIES_EXAMINED}
     * entities, starting after the previous pass's offset and wrapping
     * once to cover the skipped head, so a huge entity list cannot make
     * one pass unbounded and orbs beyond the cap are not starved forever.
     */
    private static List<OrbSnapshot> scan(ServerLevel level, int cap) {
        int offset = scanOffsets.getOrDefault(level, 0);
        List<OrbSnapshot> found = new ArrayList<>();
        int[] examined = {0};
        boolean[] reachedEnd = {false};
        collect(level, cap, offset, MAX_ENTITIES_EXAMINED, found, examined, reachedEnd);
        boolean fullScan = reachedEnd[0] && offset == 0;
        if (reachedEnd[0] && offset > 0 && examined[0] < MAX_ENTITIES_EXAMINED
                && found.size() < MAX_ORBS_SCANNED) {
            // Wrap: examine only the skipped head (first `offset` entities).
            int wrapLimit = Math.min(MAX_ENTITIES_EXAMINED, examined[0] + offset);
            boolean[] wrapEnd = {false};
            collect(level, cap, 0, wrapLimit, found, examined, wrapEnd);
            fullScan = examined[0] >= wrapLimit || wrapEnd[0];
        }
        scanOffsets.put(level, XpMergeLogic.nextScanOffset(offset, examined[0], fullScan));
        return found;
    }

    private static void collect(ServerLevel level, int cap, int skip, int examineLimit,
                                List<OrbSnapshot> found, int[] examined,
                                boolean[] reachedEnd) {
        int skipped = 0;
        for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
            if (skipped < skip) { skipped++; continue; }
            if (examined[0] >= examineLimit || found.size() >= MAX_ORBS_SCANNED) {
                reachedEnd[0] = false;
                return;
            }
            examined[0]++;
            if (e instanceof ExperienceOrb orb && !orb.isRemoved() && orb.isAlive()
                    && orb.tickCount > MIN_ORB_AGE_TICKS) {
                int count = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) orb).vexor$getCount();
                if (!accessorObserved) {
                    accessorObserved = true;
                    MixinDiagnosticsLog.mark("ExperienceOrbAccessor");
                }
                int total = XpMergeLogic.totalValue(orb.getValue(), count, cap);
                if (total > 0) found.add(new OrbSnapshot(orb, orb.getValue(), count, total));
            }
        }
        reachedEnd[0] = true;
    }

    private static void mergeGroup(ServerLevel level, List<OrbSnapshot> snapshots,
                                   XpMergeLogic.Group g, int cap) {
        // Revalidate every member immediately before merging.
        long recomputed = 0;
        for (int idx : g.memberIndexes()) {
            OrbSnapshot s = snapshots.get(idx);
            ExperienceOrb orb = s.orb();
            if (orb.isRemoved() || !orb.isAlive() || orb.level() != level) return;
            int count = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) orb).vexor$getCount();
            if (orb.getValue() != s.value() || count != s.count()) return;
            int total = XpMergeLogic.totalValue(orb.getValue(), count, cap);
            if (total != s.total()) return;
            recomputed += total;
        }
        if (recomputed != g.totalValue()) return;

        // Destination safety: not inside a full collision block, and clear
        // line-of-sight to every member (no merging through walls).
        Vec3 dest = new Vec3(g.x(), g.y(), g.z());
        BlockPos destPos = BlockPos.containing(dest);
        if (level.getBlockState(destPos).isCollisionShapeFullBlock(level, destPos)) return;
        for (int idx : g.memberIndexes()) {
            ExperienceOrb member = snapshots.get(idx).orb();
            HitResult hit = level.clip(new ClipContext(dest, member.position(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, member));
            if (hit.getType() != HitResult.Type.MISS) return;
        }

        ExperienceOrb merged = new ExperienceOrb(level, g.x(), g.y(), g.z(), g.totalValue());
        merged.setDeltaMovement(Vec3.ZERO);
        if (!level.addFreshEntity(merged)) return; // keep originals
        // The merged orb must carry exactly totalValue (value * count);
        // anything else would invent or destroy XP, so undo the spawn.
        int mergedCount = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) merged).vexor$getCount();
        if (XpMergeLogic.totalValue(merged.getValue(), mergedCount, cap) != g.totalValue()) {
            merged.discard();
            return;
        }
        for (int idx : g.memberIndexes()) snapshots.get(idx).orb().discard();
    }
}
