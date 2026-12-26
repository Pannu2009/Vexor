package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.model.SurfacePaint;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plain-Java test harness (no test framework dependency): run {@code main},
 * any failure throws AssertionError.
 *
 * <p>Cells are built with the {@link CellView} canonical constructor so
 * the harness does not depend on factory-method parameter meanings.
 * {@code SectionData.address()} is assumed to return the existing
 * {@code core.SectionAddress}; the mesher itself never reads the address.
 */
public final class BlockMesherTest {

    private static int checks;
    private static final BlockMesher MESHER = new BlockMesher();

    public static void main(String[] args) {
        singleCube();
        twoAdjacentCubes();
        solidSectionShellOnly();
        opaqueNextToTranslucent();
        translucentSameStateSeam();
        cutoutPairKeepsInternalFaces();
        fluidAdjacency();
        nonFullCubeEmitsNothingButDoesNotOcclude();
        borderNeighbourOccludes();
        farSectionStaysLocal();
        cancellation();
        paintedQuadValidation();
        meshResultValidation();
        System.out.println("BlockMesherTest: all " + checks + " checks passed");
    }

    // ---------------------------------------------------------------- tests

    private static void singleCube() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0), 3, 12);
        section.set(8, 8, 8, opaque(7, 0xFF336699));
        MeshResult result = MESHER.mesh(section);

        check(result.quadCount() == 6, "single cube = 6 faces, got " + result.quadCount());
        check(result.opaqueCount() == 6 && result.cutoutCount() == 0
                && result.translucentCount() == 0, "single cube counts");
        check(!result.cancelled(), "single cube not cancelled");

        Set<Integer> faces = new HashSet<>();
        for (PaintedQuad quad : result.quads()) {
            faces.add(quad.faceDirection());
            check(quad.paint().kind() == SurfaceKind.OPAQUE, "paint kind opaque");
            check(quad.paint().tintSlot() == SurfacePaint.NO_TINT, "tint slot none");
            for (int corner = 0; corner < 4; corner++) {
                check(quad.argb()[corner] == 0xFF336699, "tint applied to argb");
                check(quad.light()[corner] == (3 | (12 << 8)),
                        "face light from neighbour air, got " + quad.light()[corner]);
                float px = quad.positions()[corner * 3];
                float py = quad.positions()[corner * 3 + 1];
                float pz = quad.positions()[corner * 3 + 2];
                check(px >= 8 && px <= 9 && py >= 8 && py <= 9 && pz >= 8 && pz <= 9,
                        "positions on the cube at (8,8,8)");
            }
            checkWindingMatchesFace(quad);
            if (quad.faceDirection() == PaintedQuad.FACE_POS_Z) {
                // Side face: u left-to-right, v bottom-to-top from outside.
                checkUv(quad, 0, 0, 0);
                checkUv(quad, 1, 1, 0);
                checkUv(quad, 2, 1, 1);
                checkUv(quad, 3, 0, 1);
            }
            if (quad.faceDirection() == PaintedQuad.FACE_POS_Y) {
                // Top face: u along +X, v along +Z.
                checkUv(quad, 0, 0, 0);
                checkUv(quad, 1, 0, 1);
                checkUv(quad, 2, 1, 1);
                checkUv(quad, 3, 1, 0);
                for (int corner = 0; corner < 4; corner++) {
                    check(quad.positions()[corner * 3 + 1] == 9.0f, "top face at y=9");
                }
            }
        }
        check(faces.equals(Set.of(0, 1, 2, 3, 4, 5)), "all six face directions present");
    }

    private static void twoAdjacentCubes() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, opaque(7, 0xFFFFFFFF));
        section.set(9, 8, 8, opaque(7, 0xFFFFFFFF));
        MeshResult result = MESHER.mesh(section);

        check(result.quadCount() == 10,
                "two adjacent cubes = 10 faces, got " + result.quadCount());
        check(result.opaqueCount() == 10, "two cubes opaque count");
        for (PaintedQuad quad : result.quads()) {
            check(!isPlaneX(quad, 9.0f), "shared internal plane x=9 has no quad");
            checkWindingMatchesFace(quad);
        }
    }

    private static void solidSectionShellOnly() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    section.set(x, y, z, opaque(7, 0xFFFFFFFF));
                }
            }
        }
        MeshResult result = MESHER.mesh(section);

        check(result.quadCount() == 6 * 256,
                "solid 16^3 = shell only 1536 faces, got " + result.quadCount());
        check(result.opaqueCount() == 1536, "solid section opaque count");
        int[] perFace = new int[6];
        for (PaintedQuad quad : result.quads()) {
            perFace[quad.faceDirection()]++;
            for (float v : quad.positions()) {
                check(v >= 0 && v <= 16, "solid section coordinate within 0..16");
            }
        }
        for (int face = 0; face < 6; face++) {
            check(perFace[face] == 256, "face " + face + " shell = 256, got " + perFace[face]);
        }
    }

    private static void opaqueNextToTranslucent() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, opaque(7, 0xFFFFFFFF));
        section.set(9, 8, 8, translucent(50, 0xFFCCEEFF));
        MeshResult result = MESHER.mesh(section);

        // Opaque keeps all 6 (glass does not occlude); glass loses the face
        // against the opaque cube: 6 + 5 = 11.
        check(result.quadCount() == 11,
                "opaque + glass = 11 faces, got " + result.quadCount());
        check(result.opaqueCount() == 6 && result.translucentCount() == 5
                && result.cutoutCount() == 0, "opaque/glass counts");

        int interfaceQuads = 0;
        for (PaintedQuad quad : result.quads()) {
            if (isPlaneX(quad, 9.0f)) {
                interfaceQuads++;
                check(quad.paint().kind() == SurfaceKind.OPAQUE,
                        "interface quad is the opaque face");
                check(quad.faceDirection() == PaintedQuad.FACE_POS_X,
                        "interface quad faces +X into the glass");
            }
            if (quad.paint().kind() == SurfaceKind.TRANSLUCENT) {
                check(quad.argb()[0] == 0xFFCCEEFF, "glass tint carried");
                check(quad.paint().tintSlot() == SurfacePaint.NO_TINT, "glass tint slot none");
            }
        }
        check(interfaceQuads == 1, "exactly one quad on the opaque/glass interface");
    }

    private static void translucentSameStateSeam() {
        FakeSection same = new FakeSection(new SectionAddress(0, 0, 0));
        same.set(8, 8, 8, translucent(50, 0xFFFFFFFF));
        same.set(9, 8, 8, translucent(50, 0xFFFFFFFF));
        MeshResult sameResult = MESHER.mesh(same);
        check(sameResult.quadCount() == 10,
                "same-state glass pair = 10 (internal seam culled), got "
                        + sameResult.quadCount());
        check(sameResult.translucentCount() == 10, "same-state glass count");

        FakeSection different = new FakeSection(new SectionAddress(0, 0, 0));
        different.set(8, 8, 8, translucent(50, 0xFFFFFFFF));
        different.set(9, 8, 8, translucent(51, 0xFFFFFFFF));
        MeshResult differentResult = MESHER.mesh(different);
        check(differentResult.quadCount() == 12,
                "different-state translucent pair = 12 (both faces kept), got "
                        + differentResult.quadCount());
    }

    private static void cutoutPairKeepsInternalFaces() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, cutout(60, 0xFF228B22));
        section.set(9, 8, 8, cutout(60, 0xFF228B22));
        MeshResult result = MESHER.mesh(section);
        check(result.quadCount() == 12,
                "cutout pair = 12 (holes can reveal internal faces), got "
                        + result.quadCount());
        check(result.cutoutCount() == 12, "cutout count");
        check(result.quads().get(0).paint().kind() == SurfaceKind.CUTOUT, "cutout paint kind");
    }

    private static void fluidAdjacency() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, opaque(7, 0xFFFFFFFF));
        section.set(9, 8, 8, fluid(70));
        MeshResult result = MESHER.mesh(section);
        check(result.quadCount() == 6,
                "opaque next to fluid = 6 (fluid emits nothing here), got "
                        + result.quadCount());
        check(result.opaqueCount() == 6, "fluid adjacency opaque count");

        FakeSection fluidOnly = new FakeSection(new SectionAddress(0, 0, 0));
        fluidOnly.set(8, 8, 8, fluid(70));
        check(MESHER.mesh(fluidOnly).quadCount() == 0, "fluid alone emits no cube faces");
    }

    private static void nonFullCubeEmitsNothingButDoesNotOcclude() {
        FakeSection slabOnly = new FakeSection(new SectionAddress(0, 0, 0));
        slabOnly.set(8, 8, 8, new CellView(CellKind.FULL_OPAQUE, 80, 0, 0, 15,
                0xFFFFFFFF, false));
        check(MESHER.mesh(slabOnly).quadCount() == 0,
                "non-full-cube emits no invented cube");

        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, opaque(7, 0xFFFFFFFF));
        section.set(9, 8, 8, new CellView(CellKind.FULL_OPAQUE, 80, 0, 0, 15,
                0xFFFFFFFF, false));
        check(MESHER.mesh(section).quadCount() == 6,
                "cube face behind a slab still emits");
    }

    private static void borderNeighbourOccludes() {
        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(0, 8, 8, opaque(7, 0xFFFFFFFF));
        section.set(-1, 8, 8, opaque(7, 0xFFFFFFFF)); // border cell of next section
        MeshResult result = MESHER.mesh(section);
        check(result.quadCount() == 5,
                "border opaque neighbour culls the -X face, got " + result.quadCount());
        for (PaintedQuad quad : result.quads()) {
            check(quad.faceDirection() != PaintedQuad.FACE_NEG_X, "no -X face emitted");
        }
    }

    private static void farSectionStaysLocal() {
        FakeSection far = new FakeSection(new SectionAddress(100000, 4, -100000));
        far.set(0, 0, 0, opaque(7, 0xFFFFFFFF));
        far.set(15, 15, 15, opaque(7, 0xFFFFFFFF));
        MeshResult farResult = MESHER.mesh(far);
        check(farResult.quadCount() == 12, "far section two corner cubes = 12 faces");
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (PaintedQuad quad : farResult.quads()) {
            for (float v : quad.positions()) {
                check(v >= 0 && v <= 16,
                        "far-section coordinate still section-local 0..16, got " + v);
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
        }
        check(min == 0.0f && max == 16.0f, "far section spans exactly 0..16");

        FakeSection near = new FakeSection(new SectionAddress(0, 0, 0));
        near.set(0, 0, 0, opaque(7, 0xFFFFFFFF));
        near.set(15, 15, 15, opaque(7, 0xFFFFFFFF));
        check(MESHER.mesh(near).quads().equals(farResult.quads()),
                "address does not change geometry: origin never baked in");
    }

    private static void cancellation() {
        FakeSection solid = new FakeSection(new SectionAddress(0, 0, 0));
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    solid.set(x, y, z, opaque(7, 0xFFFFFFFF));
                }
            }
        }
        solid.cancelAfter(0); // first poll already reports cancelled
        MeshResult immediate = MESHER.mesh(solid);
        check(immediate.cancelled() && immediate.quadCount() == 0,
                "cancelled before meshing = empty partial, flagged");

        // Polls happen before each y-layer: allowing 2 polls meshes layers
        // y=0 (bottom 256 + sides 64) and y=1 (sides 64), then stops.
        solid.cancelAfter(2);
        MeshResult partial = MESHER.mesh(solid);
        check(partial.cancelled(), "mid-mesh cancellation flagged");
        check(partial.quadCount() == 384,
                "partial mesh = 384 quads from 2 layers, got " + partial.quadCount());
        check(partial.opaqueCount() == 384, "partial counts describe the partial list");
    }

    private static void paintedQuadValidation() {
        SurfacePaint paint = SurfacePaint.of(SurfaceKind.OPAQUE);
        float[] positions = {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1};
        float[] uvs = {0, 0, 1, 0, 1, 1, 0, 1};
        int[] argb = {0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF};
        int[] light = {15 | (15 << 8), 15 | (15 << 8), 15 | (15 << 8), 15 | (15 << 8)};

        PaintedQuad quad = new PaintedQuad(positions, uvs, argb, light, paint,
                PaintedQuad.FACE_POS_Z);
        positions[0] = 5;
        check(quad.positions()[0] == 0, "constructor copies positions");
        quad.positions()[0] = 5;
        check(quad.positions()[0] == 0, "accessor returns a copy");
        check(quad.normalZ() == 1 && quad.normalX() == 0 && quad.normalY() == 0,
                "normal derived from face direction");

        float[] good = {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1};
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                new float[11], uvs, argb, light, paint, 5), "short positions rejected");
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, new float[7], argb, light, paint, 5), "short uvs rejected");
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, uvs, new int[3], light, paint, 5), "short argb rejected");
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, uvs, argb, new int[5], paint, 5), "long light rejected");
        float[] worldBaked = good.clone();
        worldBaked[0] = 100000 * 16.0f;
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                worldBaked, uvs, argb, light, paint, 5),
                "world-baked coordinate rejected");
        float[] negative = good.clone();
        negative[1] = -0.5f;
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                negative, uvs, argb, light, paint, 5), "negative coordinate rejected");
        float[] nanUv = uvs.clone();
        nanUv[0] = Float.NaN;
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, nanUv, argb, light, paint, 5), "NaN uv rejected");
        int[] badLight = light.clone();
        badLight[0] = 16; // block level 16 does not fit the nibble packing
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, uvs, argb, badLight, paint, 5), "out-of-range packed light rejected");
        expectThrows(IllegalArgumentException.class, () -> new PaintedQuad(
                good, uvs, argb, light, paint, 6), "face direction 6 rejected");
        expectThrows(NullPointerException.class, () -> new PaintedQuad(
                good, uvs, argb, light, null, 5), "null paint rejected");
    }

    private static void meshResultValidation() {
        check(MeshResult.empty().quadCount() == 0 && !MeshResult.empty().cancelled(),
                "empty result");
        expectThrows(IllegalArgumentException.class,
                () -> new MeshResult(List.of(), 1, 0, 0, false),
                "counts not summing to list size rejected");
        expectThrows(IllegalArgumentException.class,
                () -> new MeshResult(List.of(), -1, 1, 0, false),
                "negative count rejected");

        FakeSection section = new FakeSection(new SectionAddress(0, 0, 0));
        section.set(8, 8, 8, opaque(7, 0xFFFFFFFF));
        MeshResult result = MESHER.mesh(section);
        expectThrows(UnsupportedOperationException.class,
                () -> result.quads().add(result.quads().get(0)),
                "result quad list is unmodifiable");
    }

    // ---------------------------------------------------------------- helpers

    private static CellView opaque(int stateId, int tintArgb) {
        return new CellView(CellKind.FULL_OPAQUE, stateId, 0, 0, 15, tintArgb, true);
    }

    private static CellView cutout(int stateId, int tintArgb) {
        return new CellView(CellKind.CUTOUT, stateId, 0, 0, 15, tintArgb, true);
    }

    private static CellView translucent(int stateId, int tintArgb) {
        return new CellView(CellKind.TRANSLUCENT, stateId, 0, 0, 15, tintArgb, true);
    }

    private static CellView fluid(int stateId) {
        return new CellView(CellKind.FLUID, stateId, 8, 0, 15, 0xFFFFFFFF, false);
    }

    private static boolean isPlaneX(PaintedQuad quad, float planeX) {
        float[] p = quad.positions();
        return p[0] == planeX && p[3] == planeX && p[6] == planeX && p[9] == planeX;
    }

    /** Winding normal (c1-c0) x (c3-c0) must equal the face direction. */
    private static void checkWindingMatchesFace(PaintedQuad quad) {
        float[] p = quad.positions();
        float ax = p[3] - p[0], ay = p[4] - p[1], az = p[5] - p[2];
        float bx = p[9] - p[0], by = p[10] - p[1], bz = p[11] - p[2];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        check(nx == quad.normalX() && ny == quad.normalY() && nz == quad.normalZ(),
                "winding normal (" + nx + "," + ny + "," + nz + ") matches face "
                        + quad.faceDirection());
    }

    private static void checkUv(PaintedQuad quad, int corner, float u, float v) {
        check(quad.uvs()[corner * 2] == u && quad.uvs()[corner * 2 + 1] == v,
                "uv corner " + corner + " expected (" + u + "," + v + ")");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }

    private static void expectThrows(Class<? extends Throwable> type, Runnable action,
                                     String label) {
        checks++;
        try {
            action.run();
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) {
                return;
            }
            throw new AssertionError("FAILED: " + label + " threw " + thrown);
        }
        throw new AssertionError("FAILED: " + label + " did not throw");
    }

    /**
     * In-memory snapshot covering the section plus the one-cell border
     * (-1..16 on each axis). Unset cells are air with the given light.
     */
    private static final class FakeSection implements SectionData {
        private final SectionAddress address;
        private final CellView[][][] cells = new CellView[18][18][18];
        /** Polls allowed before cancelled() starts returning true. */
        private int cancelAfterPolls = Integer.MAX_VALUE;
        private int polls;

        FakeSection(SectionAddress address) {
            this(address, 0, 15);
        }

        FakeSection(SectionAddress address, int airBlockLight, int airSkyLight) {
            this.address = address;
            CellView air = new CellView(CellKind.AIR, 0, 0,
                    airBlockLight, airSkyLight, 0xFFFFFFFF, false);
            for (int x = 0; x < 18; x++) {
                for (int y = 0; y < 18; y++) {
                    for (int z = 0; z < 18; z++) {
                        cells[x][y][z] = air;
                    }
                }
            }
        }

        void set(int x, int y, int z, CellView cell) {
            cells[x + 1][y + 1][z + 1] = cell;
        }

        /** Arms cancellation and resets the poll counter for a fresh mesh. */
        void cancelAfter(int pollsAllowed) {
            cancelAfterPolls = pollsAllowed;
            polls = 0;
        }

        @Override
        public SectionAddress address() {
            return address;
        }

        @Override
        public CellView cell(int x, int y, int z) {
            if (x < -1 || x > 16 || y < -1 || y > 16 || z < -1 || z > 16) {
                throw new IndexOutOfBoundsException(
                        "cell (" + x + "," + y + "," + z + ") outside -1..16");
            }
            return cells[x + 1][y + 1][z + 1];
        }

        @Override
        public boolean cancelled() {
            polls++;
            return polls > cancelAfterPolls;
        }
    }
}
