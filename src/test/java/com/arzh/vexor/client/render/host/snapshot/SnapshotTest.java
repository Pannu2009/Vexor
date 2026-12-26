package com.arzh.vexor.client.render.host.snapshot;

import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.bake.SectionSnapshot;
import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.concurrent.atomic.AtomicBoolean;

/** Plain main-method tests for the snapshot layer. Run: java SnapshotTest */
public final class SnapshotTest {

    private static int failures;

    private static void check(boolean condition, String name) {
        System.out.println((condition ? "PASS " : "FAIL ") + name);
        if (!condition) {
            failures++;
        }
    }

    private static void checkThrows(Runnable body, String name) {
        try {
            body.run();
            check(false, name);
        } catch (IllegalArgumentException | IndexOutOfBoundsException
                 | NullPointerException expected) {
            check(true, name);
        }
    }

    public static void main(String[] args) {
        factoriesAndValidation();
        borderRingAndDefaults();
        immutabilityAndFill();
        rangeBehaviour();
        cancellationAndBridge();
        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILURES");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void factoriesAndValidation() {
        CellView air = CellView.air();
        check(air.kind() == CellKind.AIR && air.isAir() && air.stateId() == 0,
                "air() is air with state id 0");
        check(CellView.air(3, 15).blockLight() == 3
                        && CellView.air(3, 15).skyLight() == 15,
                "air(block, sky) carries light");

        CellView stone = CellView.opaque(42);
        check(stone.kind() == CellKind.FULL_OPAQUE && stone.fullCube()
                        && stone.hidesNeighbourFace()
                        && stone.tintArgb() == CellView.NO_TINT
                        && stone.fluidHeightEighths() == 0,
                "opaque() is a full untinted cube that hides neighbour faces");

        CellView water = CellView.fluid(7, 6, 0xFF3F76E4, 2, 14);
        check(water.kind() == CellKind.FLUID
                        && water.fluidHeightEighths() == 6
                        && water.tintArgb() == 0xFF3F76E4
                        && water.blockLight() == 2 && water.skyLight() == 14
                        && !water.hidesNeighbourFace(),
                "fluid() keeps height, tint and light");

        check(CellView.cutout(9, 0xFF7CBD4B, 0, 15).kind() == CellKind.CUTOUT
                        && CellView.translucent(10, CellView.NO_TINT, 0, 15)
                                .kind() == CellKind.TRANSLUCENT,
                "cutout()/translucent() kinds");

        CellView relit = stone.withLight(11, 4).withTint(0xFF00FF00);
        check(relit.blockLight() == 11 && relit.skyLight() == 4
                        && relit.tintArgb() == 0xFF00FF00
                        && relit.stateId() == 42 && stone.blockLight() == 0,
                "withLight/withTint copy, original unchanged");

        checkThrows(() -> CellView.fluid(7, 9, 0), "fluid height 9 rejected");
        checkThrows(() -> CellView.fluid(7, -1, 0), "fluid height -1 rejected");
        checkThrows(() -> CellView.opaque(1, 16, 0), "block light 16 rejected");
        checkThrows(() -> CellView.opaque(1, 0, -1), "sky light -1 rejected");
        checkThrows(() -> new CellView(null, 0, 0, 0, 0, 0, false),
                "null kind rejected");
        // Boundary values are accepted.
        check(CellView.fluid(7, 8, 0, 15, 15).fluidHeightEighths() == 8
                        && CellView.fluid(7, 0, 0).fluidHeightEighths() == 0,
                "fluid height 0 and 8, light 15 accepted");
    }

    private static void borderRingAndDefaults() {
        SectionAddress address = new SectionAddress(3, -1, 7);
        ArraySectionData.SectionBuilder builder = ArraySectionData.builder();
        builder.set(0, 0, 0, CellView.opaque(1));
        builder.set(15, 15, 15, CellView.opaque(2));
        // Border ring: faces, an edge and both extreme corners.
        builder.set(-1, 8, 8, CellView.opaque(3));
        builder.set(16, 8, 8, CellView.opaque(4));
        builder.set(8, -1, 16, CellView.fluid(5, 8, 0xFF0000FF));
        builder.set(-1, -1, -1, CellView.opaque(6));
        builder.set(16, 16, 16, CellView.opaque(7));
        ArraySectionData data = builder.build(address);

        check(data.address().equals(address), "address round-trips");
        check(data.cell(0, 0, 0).stateId() == 1
                        && data.cell(15, 15, 15).stateId() == 2,
                "interior corners readable");
        check(data.cell(-1, 8, 8).stateId() == 3
                        && data.cell(16, 8, 8).stateId() == 4,
                "border faces readable");
        check(data.cell(8, -1, 16).kind() == CellKind.FLUID
                        && data.cell(-1, -1, -1).stateId() == 6
                        && data.cell(16, 16, 16).stateId() == 7,
                "border edge and corners readable");
        check(data.cell(8, 8, 8).isAir() && data.cell(-1, 0, 0).isAir(),
                "unset interior and border cells default to air");
        check(data.interiorNonAirCount() == 2 && !data.isEmpty(),
                "interior non-air count ignores the border ring");
        check(SectionData.SIZE == 16 && SectionData.SPAN == 18
                        && SectionData.MIN == -1 && SectionData.MAX == 16,
                "size constants: 16 interior, 18 with border");
    }

    private static void immutabilityAndFill() {
        SectionAddress address = new SectionAddress(0, 0, 0);
        ArraySectionData.SectionBuilder builder = ArraySectionData.builder();
        builder.set(1, 2, 3, CellView.opaque(11));
        ArraySectionData built = builder.build(address);

        builder.set(1, 2, 3, CellView.opaque(99));
        builder.fill(CellView.opaque(55));
        check(built.cell(1, 2, 3).stateId() == 11
                        && built.cell(0, 0, 0).isAir(),
                "builder edits after build do not leak into the snapshot");

        ArraySectionData filled = ArraySectionData.builder()
                .fill(CellView.opaque(21, 5, 6)).build(address);
        check(filled.cell(-1, -1, -1).stateId() == 21
                        && filled.cell(16, 16, 16).stateId() == 21
                        && filled.cell(8, 8, 8).blockLight() == 5,
                "fill() covers interior and border ring");
        check(filled.interiorNonAirCount() == 4096,
                "filled interior counts all 16^3 cells");

        ArraySectionData empty = ArraySectionData.empty(address);
        check(empty.isEmpty() && empty.interiorNonAirCount() == 0
                        && empty.cell(16, 16, 16).isAir(),
                "empty() is all air including border");

        checkThrows(() -> ArraySectionData.builder().set(0, 0, 0, null),
                "builder rejects null cell");
        checkThrows(() -> ArraySectionData.builder().build(null),
                "build rejects null address");
    }

    private static void rangeBehaviour() {
        ArraySectionData data = ArraySectionData.empty(new SectionAddress(0, 0, 0));
        checkThrows(() -> data.cell(17, 0, 0), "cell x=17 throws");
        checkThrows(() -> data.cell(0, -2, 0), "cell y=-2 throws");
        checkThrows(() -> data.cell(0, 0, 100), "cell z=100 throws");
        checkThrows(() -> ArraySectionData.builder()
                        .set(-2, 0, 0, CellView.air()),
                "builder set outside -1..16 throws");
        check(data.cellOrAir(17, 0, 0).isAir()
                        && data.cellOrAir(0, 0, 0) == data.cell(0, 0, 0),
                "cellOrAir is air outside, real cell inside");
        check(SectionData.inRange(-1, 16, 0) && !SectionData.inRange(0, 0, 17),
                "inRange covers exactly -1..16");
    }

    private static void cancellationAndBridge() {
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        SectionAddress address = new SectionAddress(-2, 4, 9);
        ArraySectionData data = ArraySectionData.builder()
                .set(0, 0, 0, CellView.opaque(31))
                .set(-1, 0, 0, CellView.opaque(32))
                .build(address, cancelFlag::get);

        SectionSnapshot bridge = SnapshotBridge.wrap(data);
        check(bridge.section().equals(new SectionRef(-2, 4, 9)),
                "bridge section() converts address to SectionRef");
        check(bridge.blockStateId(0, 0, 0) == 31
                        && bridge.blockStateId(-1, 0, 0) == 32
                        && bridge.blockStateId(5, 5, 5) == 0,
                "bridge blockStateId reads state ids, border included");
        check(!bridge.cancellationRequested() && !data.cancelled(),
                "not cancelled before the flag flips");
        cancelFlag.set(true);
        check(bridge.cancellationRequested() && data.cancelled(),
                "cancellation is live through data and bridge");
        check(((SnapshotBridge) bridge).data() == data,
                "bridge exposes the wrapped SectionData");
        check(!ArraySectionData.empty(address).cancelled(),
                "plain build(address) is never cancelled");
        checkThrows(() -> new SnapshotBridge(null), "bridge rejects null data");
    }
}
