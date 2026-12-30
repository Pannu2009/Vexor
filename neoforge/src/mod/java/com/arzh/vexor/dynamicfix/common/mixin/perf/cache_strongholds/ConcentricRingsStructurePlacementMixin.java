package com.arzh.vexor.dynamicfix.common.mixin.perf.cache_strongholds;

import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cheap radius pre-check for ring placement. Ring positions always land
 * within a computable annulus around the origin, so chunks clearly inside
 * the inner radius or beyond the outer one are rejected without running the
 * full placement test. The bounds include slack for the random angular
 * jitter, the biome-snap search and coordinate rounding, so no genuine ring
 * chunk is ever rejected.
 */
@Mixin(ConcentricRingsStructurePlacement.class)
public class ConcentricRingsStructurePlacementMixin {

    // Biome snapping can move a position by up to this many sections per axis.
    @Unique
    private static final int VEXOR$SNAP_SECTIONS = 7;

    // Worst-case displacement from rounding a position to whole chunks.
    @Unique
    private static final double VEXOR$ROUNDING_SLACK = Math.sqrt(2.0) * 0.5;

    // Worst-case displacement from biome snapping, diagonally.
    @Unique
    private static final double VEXOR$SNAP_SLACK = VEXOR$SNAP_SECTIONS * Math.sqrt(2.0);

    @Unique
    private static final double VEXOR$TOTAL_SLACK = VEXOR$ROUNDING_SLACK + VEXOR$SNAP_SLACK;

    @Shadow
    @Final
    private int distance;

    @Shadow
    @Final
    private int spread;

    @Shadow
    @Final
    private int count;

    /** Squared distance below which no ring position can fall. */
    @Unique
    private long vexor$innerRadiusSq;

    /** Squared distance above which no ring position can fall. */
    @Unique
    private long vexor$outerRadiusSq;

    @Inject(method = "<init>(Lnet/minecraft/core/Vec3i;Lnet/minecraft/world/level/levelgen/structure/placement/StructurePlacement$FrequencyReductionMethod;FILjava/util/Optional;IIILnet/minecraft/core/HolderSet;)V",
            at = @At("RETURN"))
    private void vexor$deriveRadiusBounds(CallbackInfo ci) {
        // Ring distance is jittered by (nextDouble() - 0.5) * distance * 2.5.
        double jitter = this.distance * 1.25;

        double nearest = Math.max(0.0, 4.0 * this.distance - jitter - VEXOR$TOTAL_SLACK);
        this.vexor$innerRadiusSq = (long) Math.floor(nearest * nearest);

        if (this.spread == 0) {
            // Vanilla divides by spread for the angle step, so positions are
            // unbounded here; keep only the inner rejection.
            this.vexor$outerRadiusSq = Long.MAX_VALUE;
            return;
        }
        double farthest = 4.0 * this.distance
                + (double) this.distance * vexor$lastRingIndex() * 6.0
                + jitter + VEXOR$TOTAL_SLACK;
        this.vexor$outerRadiusSq = (long) Math.ceil(farthest * farthest);
    }

    /** Index of the outermost ring, following the vanilla ring-growth rule. */
    @Unique
    private int vexor$lastRingIndex() {
        int perRing = this.spread;
        int placed = 0;
        int ring = 0;
        while (placed + perRing < this.count) {
            placed += perRing;
            ring++;
            perRing += 2 * perRing / (ring + 1);
            perRing = Math.min(perRing, this.count - placed);
        }
        return ring;
    }

    @Inject(method = "isPlacementChunk", at = @At("HEAD"), cancellable = true)
    private void vexor$rejectOutsideAnnulus(ChunkGeneratorStructureState structureState, int x, int z,
                                            CallbackInfoReturnable<Boolean> cir) {
        long distSq = (long) x * x + (long) z * z;
        if (distSq < this.vexor$innerRadiusSq || distSq > this.vexor$outerRadiusSq) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
