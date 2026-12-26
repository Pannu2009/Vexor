package com.arzh.vexor.feature.xp;

import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * total) are never touched; the entity scan iterates at most
 * {@link #MAX_ENTITIES_ITERATED_PER_PASS} entities per pass in total
 * (cursor-based, wrap included — there is no uncounted skip loop), and
 * dimensions are desynced so they do not all scan on the same tick; every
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
    /** Max entities iterated per pass in total, wrap included. */
    static final int MAX_ENTITIES_ITERATED_PER_PASS = 8192;
    private static final int MAX_ORBS_SCANNED = 512;
    private static final int MAX_GROUPS_PER_RUN = 64;
    private static final int MIN_ORB_AGE_TICKS = 10;
    private static boolean errorLogged;
    private static boolean accessorObserved;
    /** Scan cursor per level; weak keys so unloaded levels go away. */
    private static final Map<ServerLevel, XpMergeLogic.ScanCursor<net.minecraft.world.entity.Entity>>
            scanCursors = Collections.synchronizedMap(new WeakHashMap<>());

    private XpOrbMerger() {}

    /** R3-04: drop a level's cursor on unload so no iterator/level leaks. */
    public static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            synchronized (scanCursors) {
                XpMergeLogic.ScanCursor<net.minecraft.world.entity.Entity> cursor =
                        scanCursors.remove(level);
                if (cursor != null) cursor.reset();
            }
        }
    }

    /** Snapshot of one orb at plan time, for revalidation before merging. */
    private record OrbSnapshot(ExperienceOrb orb, int value, int count, int total) {}

    public static void onLevelTick(LevelTickEvent.Post event) {
        try {
            if (!VexorConfig.moduleAllowed("xp-orb-merge") || !VexorConfig.mergeXpOrbs) return;
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            // Desync dimensions: each dimension scans on its own tick
            // offset within the interval, never all on the same tick.
            int phase = Math.floorMod(
                    level.dimension().location().toString().hashCode(), INTERVAL_TICKS);
            if (Math.floorMod(level.getGameTime() + phase, INTERVAL_TICKS) != 0) return;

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
     * True-bounded rotating scan: iterate at most
     * {@link #MAX_ENTITIES_ITERATED_PER_PASS} entities in total this pass
     * (wrap to the head included, no uncounted skipping), starting from
     * the level's cursor so orbs past the budget are reached on later
     * passes instead of starving.
     */
    private static List<OrbSnapshot> scan(ServerLevel level, int cap) {
        XpMergeLogic.ScanCursor<net.minecraft.world.entity.Entity> cursor;
        synchronized (scanCursors) {
            cursor = scanCursors.computeIfAbsent(level, k -> new XpMergeLogic.ScanCursor<>());
        }
        var window = cursor.scanWindow(
                () -> level.getAllEntities().iterator(),
                MAX_ENTITIES_ITERATED_PER_PASS, MAX_ORBS_SCANNED,
                e -> snapshotIfOrb(e, cap));
        // Belt-and-braces (R3-01): matched orbs are unique by identity.
        // The cursor no longer wraps, but a modded entity iterable that
        // repeats an entity must never let one orb count twice.
        java.util.Set<ExperienceOrb> seen =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        List<OrbSnapshot> unique = new ArrayList<>(window.matched().size());
        for (OrbSnapshot s : window.matched()) {
            if (seen.add(s.orb())) unique.add(s);
        }
        return unique;
    }

    private static Optional<OrbSnapshot> snapshotIfOrb(
            net.minecraft.world.entity.Entity e, int cap) {
        if (e instanceof ExperienceOrb orb && !orb.isRemoved() && orb.isAlive()
                && orb.tickCount > MIN_ORB_AGE_TICKS) {
            int count = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) orb).vexor$getCount();
            if (!accessorObserved) {
                accessorObserved = true;
                MixinDiagnosticsLog.mark("ExperienceOrbAccessor");
            }
            int total = XpMergeLogic.totalValue(orb.getValue(), count, cap);
            if (total > 0) {
                return Optional.of(new OrbSnapshot(orb, orb.getValue(), count, total));
            }
        }
        return Optional.empty();
    }

    private static void mergeGroup(ServerLevel level, List<OrbSnapshot> snapshots,
                                   XpMergeLogic.Group g, int cap) {
        // Distinct members only (R3-01): a group naming the same orb
        // twice would count its XP twice. Refuse, never merge.
        java.util.Set<ExperienceOrb> distinct =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int idx : g.memberIndexes()) {
            if (!distinct.add(snapshots.get(idx).orb())) return;
        }
        if (distinct.size() < 2) return;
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
        // Revalidate after spawn: a join-event handler may have discarded
        // the merged orb, or a member may have been picked up / changed
        // during spawn. The merged orb must also carry exactly totalValue
        // (value * count); anything else would invent or destroy XP, so
        // undo the spawn and keep the originals.
        int mergedCount = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) merged).vexor$getCount();
        boolean membersIntact = true;
        for (int idx : g.memberIndexes()) {
            OrbSnapshot s = snapshots.get(idx);
            ExperienceOrb orb = s.orb();
            int count = ((com.arzh.vexor.mixin.ExperienceOrbAccessor) orb).vexor$getCount();
            if (orb.isRemoved() || !orb.isAlive() || orb.level() != level
                    || orb.getValue() != s.value() || count != s.count()) {
                membersIntact = false;
                break;
            }
        }
        if (!membersIntact || merged.isRemoved() || !merged.isAlive()
                || XpMergeLogic.totalValue(merged.getValue(), mergedCount, cap)
                        != g.totalValue()) {
            merged.discard();
            return;
        }
        for (int idx : g.memberIndexes()) snapshots.get(idx).orb().discard();
    }
}
