package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.host.snapshot.ArraySectionData;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.culling.CoverKind;
import com.arzh.vexor.culling.CullCounters;
import com.arzh.vexor.culling.DistancePolicy;
import com.arzh.vexor.culling.FaceCoverMask;
import com.arzh.vexor.culling.NeighbourCover;

/**
 * Plain-Java harness for the lane-6 wiring: adapter mapping, gate,
 * counters, coordinator arbitration on the mesher path, fail-open.
 * Run {@code main}; any failure throws AssertionError.
 */
public final class FaceCullWiringTest {

    private static int checks;

    public static void main(String[] args) {
        adapterMapping();
        gateOnMatchesOldInlineRule();
        gateOffDrawsEverything();
        countersTrackVerdicts();
        neighbourLookupFailureDraws();
        translucentZeroStateDraws();
        suppliedMaskFutureProofsPartialShapes();
        System.out.println("FaceCullWiringTest: all " + checks + " checks passed");
    }

    // ------------------------------------------------------------ adapter

    private static void adapterMapping() {
        check(CellCoverAdapter.neighbourCover(null).kind() == CoverKind.UNKNOWN,
                "null neighbour = UNKNOWN cover");
        check(CellCoverAdapter.neighbourCover(CellView.air()).kind() == CoverKind.EMPTY,
                "air neighbour = EMPTY");
        check(CellCoverAdapter.neighbourCover(fluid(70)).kind() == CoverKind.EMPTY,
                "fluid neighbour = EMPTY (does not occlude solid face)");

        NeighbourCover opaque = CellCoverAdapter.neighbourCover(opaque(7));
        check(opaque.kind() == CoverKind.OPAQUE && opaque.mask().coversFully(),
                "opaque full cube = OPAQUE + FULL mask");

        NeighbourCover slab = CellCoverAdapter.neighbourCover(
                new CellView(CellKind.FULL_OPAQUE, 80, 0, 0, 15, 0xFFFFFFFF, false));
        check(slab.kind() == CoverKind.OPAQUE && slab.mask().bits() == 0,
                "opaque slab under-claims to NONE mask");

        NeighbourCover glass = CellCoverAdapter.neighbourCover(translucent(50));
        check(glass.kind() == CoverKind.TRANSLUCENT && glass.mask().coversFully()
                && glass.materialId() == 50, "glass = TRANSLUCENT + FULL + material");

        NeighbourCover leaves = CellCoverAdapter.neighbourCover(cutout(60));
        check(leaves.materialId() == 0, "cutout claims no material identity");

        check(CellCoverAdapter.selfKind(translucent(50)) == CoverKind.TRANSLUCENT
                && CellCoverAdapter.selfMaterial(translucent(50)) == 50,
                "translucent self carries material");
        check(CellCoverAdapter.selfKind(cutout(60)) == CoverKind.UNKNOWN
                && CellCoverAdapter.selfMaterial(cutout(60)) == 0,
                "cutout self is not translucent to the judge");
        check(CellCoverAdapter.selfKind(null) == CoverKind.UNKNOWN,
                "null self fails open");
    }

    // ------------------------------------------------------------- mesher

    private static void gateOnMatchesOldInlineRule() {
        BlockMesher mesher = new BlockMesher(FaceCullWiring.meshOnly());
        check(meshPair(mesher, opaque(7), opaque(7)) == 10, "opaque pair = 10");
        check(meshPair(mesher, translucent(50), translucent(50)) == 10,
                "same glass pair = 10 (seam culled)");
        check(meshPair(mesher, translucent(50), translucent(51)) == 12,
                "different glass pair = 12");
        check(meshPair(mesher, cutout(60), cutout(60)) == 12,
                "cutout pair = 12 (internal faces kept)");
        check(meshPair(mesher, opaque(7), translucent(50)) == 11,
                "opaque + glass = 11");
        check(meshPair(mesher, opaque(7), fluid(70)) == 6,
                "opaque + fluid = 6 (fluid emits nothing here)");
        check(meshPair(mesher, opaque(7),
                new CellView(CellKind.FULL_OPAQUE, 80, 0, 0, 15, 0xFFFFFFFF, false)) == 6,
                "cube behind slab keeps its face");
        // Default constructor keeps previous behaviour too.
        check(meshPair(new BlockMesher(), opaque(7), opaque(7)) == 10,
                "default mesher culls like before");
    }

    private static void gateOffDrawsEverything() {
        FaceCullWiring wiring = FaceCullWiring.of(false,
                DistancePolicy.fromRenderDistance(12));
        BlockMesher mesher = new BlockMesher(wiring);
        check(meshPair(mesher, opaque(7), opaque(7)) == 12,
                "gate off: internal faces draw too");
        CullCounters.Snapshot snap = wiring.stats().culling();
        check(snap.facesDrawnGateOff() == 12 && snap.facesCulled() == 0,
                "gate-off faces counted, none culled: " + snap);

        wiring.setEnabled(true);
        check(meshPair(mesher, opaque(7), opaque(7)) == 10,
                "gate flipped on: culling resumes on same mesher");
    }

    private static void countersTrackVerdicts() {
        FaceCullWiring wiring = FaceCullWiring.meshOnly();
        BlockMesher mesher = new BlockMesher(wiring);
        meshPair(mesher, opaque(7), opaque(7)); // 12 faces considered, 2 culled
        CullCounters.Snapshot snap = wiring.stats().culling();
        check(snap.facesCulled() == 2, "2 internal faces culled: " + snap);
        check(snap.facesDrawn() == 10, "10 faces drawn: " + snap);
        check(snap.facesDrawnUnknown() == 0 && snap.facesDrawnGateOff() == 0,
                "no unknown/gate-off draws: " + snap);
        check(wiring.stats().failOpenErrors() == 0
                && wiring.stats().neighbourLookupFailures() == 0,
                "no fail-open events on a clean snapshot");
        // Coordinator domains other than face must stay untouched here.
        check(snap.sectionsSkipped() == 0 && snap.entityRendersSkipped() == 0
                && snap.entityTicksSkipped() == 0,
                "meshing skips no section/entity work: " + snap);
    }

    private static void neighbourLookupFailureDraws() {
        FaceCullWiring wiring = FaceCullWiring.meshOnly();
        BlockMesher mesher = new BlockMesher(wiring);
        ArraySectionData edge = ArraySectionData.builder()
                .set(15, 8, 8, opaque(7))
                .build(new SectionAddress(0, 0, 0));
        SectionData edgeBroken = new SectionData() {
            @Override public SectionAddress address() { return edge.address(); }
            @Override public boolean cancelled() { return false; }
            @Override public CellView cell(int x, int y, int z) {
                if (x == 16) {
                    throw new IllegalStateException("border section unloaded");
                }
                return edge.cell(x, y, z);
            }
        };
        MeshResult result = mesher.mesh(edgeBroken);
        check(result.quadCount() == 6,
                "unreadable border neighbour: face draws, cube = 6, got "
                        + result.quadCount());
        check(wiring.stats().neighbourLookupFailures() == 1,
                "one lookup failure counted");
        check(wiring.stats().culling().facesDrawnUnknown() == 1,
                "drawn as unknown cover");
    }

    private static void translucentZeroStateDraws() {
        BlockMesher mesher = new BlockMesher(FaceCullWiring.meshOnly());
        check(meshPair(mesher, translucent(0), translucent(0)) == 12,
                "stateId 0 claims no identity: internal faces draw (fail-open)");
    }

    private static void suppliedMaskFutureProofsPartialShapes() {
        // A shape that fills this one face without filling the cube
        // (producer-supplied FULL mask) culls through the same judge;
        // a half mask never does. Mesher passes no mask today because
        // CellView carries no shape — this pins the adapter contract.
        CellView slab = new CellView(CellKind.FULL_OPAQUE, 80, 0, 0, 15,
                0xFFFFFFFF, false);
        FaceCullWiring wiring = FaceCullWiring.meshOnly();
        check(CellCoverAdapter.neighbourCover(slab, FaceCoverMask.FULL)
                .mask().coversFully(), "supplied FULL mask honoured");
        check(!CellCoverAdapter.neighbourCover(slab,
                FaceCoverMask.rectangle(0, 0, 4, 2)).mask().coversFully(),
                "supplied half mask stays partial");
        check(wiring.drawFace(opaque(7), slab),
                "no mask from mesher path today: slab neighbour draws");
    }

    // ------------------------------------------------------------ helpers

    private static int meshPair(BlockMesher mesher, CellView a, CellView b) {
        ArraySectionData section = ArraySectionData.builder()
                .set(8, 8, 8, a)
                .set(9, 8, 8, b)
                .build(new SectionAddress(0, 0, 0));
        return mesher.mesh(section).quadCount();
    }

    private static CellView opaque(int stateId) {
        return new CellView(CellKind.FULL_OPAQUE, stateId, 0, 0, 15, 0xFFFFFFFF, true);
    }

    private static CellView cutout(int stateId) {
        return new CellView(CellKind.CUTOUT, stateId, 0, 0, 15, 0xFFFFFFFF, true);
    }

    private static CellView translucent(int stateId) {
        return new CellView(CellKind.TRANSLUCENT, stateId, 0, 0, 15, 0xFFFFFFFF, true);
    }

    private static CellView fluid(int stateId) {
        return new CellView(CellKind.FLUID, stateId, 8, 0, 15, 0xFFFFFFFF, false);
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
