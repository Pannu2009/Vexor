package com.arzh.vexor.client.render.host.fluid;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.QuadPaint;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.host.mesher.PaintedQuad;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.model.QuadDraft;
import com.arzh.vexor.client.render.model.SurfacePaint;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain main() harness (no test framework in this tree). Run:
 * java -cp <classes> com.arzh.vexor.client.render.host.fluid.FluidSeamTest
 * Exits non-zero on the first failed check.
 */
public final class FluidSeamTest {

    private static int checks;

    public static void main(String[] args) {
        singleFluidCell();
        twoStackedFluid();
        fluidNextToOpaque();
        slopeAveraging();
        seamRoundTrip();
        encodeBytes();
        System.out.println("FluidSeamTest: ALL " + checks + " CHECKS PASSED");
    }

    // One isolated full fluid cell: top + bottom + 4 sides = 6 faces.
    private static void singleFluidCell() {
        FakeSection section = new FakeSection();
        section.put(8, 8, 8, fluid(8));
        List<PaintedQuad> quads = FluidMesher.mesh(section);
        check(quads.size() == 6, "single fluid cell faces == 6, got " + quads.size());
        for (int face = 0; face <= 5; face++) {
            check(countFace(quads, face) == 1, "single cell has exactly one face " + face);
        }
        PaintedQuad top = onlyFace(quads, FluidMesher.FACE_UP);
        for (int c = 0; c < 4; c++) {
            check(top.positions()[c * 3 + 1] == 8.0f + FluidMesher.FULL_SURFACE_HEIGHT,
                    "full cell top at y=8+15/16, corner " + c);
            check(top.argb()[c] == 0x803366CC, "top tint from cell, corner " + c);
            check(top.light()[c] == (3 | (14 << 8)), "top light from cell above, corner " + c);
        }
        check(top.paint().kind() == SurfaceKind.TRANSLUCENT, "fluid paint TRANSLUCENT");
    }

    // Two stacked fluid cells: no internal top/bottom between them.
    private static void twoStackedFluid() {
        FakeSection section = new FakeSection();
        section.put(8, 8, 8, fluid(8));
        section.put(8, 9, 8, fluid(8));
        List<PaintedQuad> quads = FluidMesher.mesh(section);
        // Lower: bottom + 4 sides. Upper: top + 4 sides. Total 10.
        check(quads.size() == 10, "stacked fluid faces == 10, got " + quads.size());
        check(countFace(quads, FluidMesher.FACE_UP) == 1, "stacked: one top total");
        check(countFace(quads, FluidMesher.FACE_DOWN) == 1, "stacked: one bottom total");
        PaintedQuad top = onlyFace(quads, FluidMesher.FACE_UP);
        check(top.positions()[1] == 9.0f + FluidMesher.FULL_SURFACE_HEIGHT,
                "stacked top belongs to upper cell");
        PaintedQuad bottom = onlyFace(quads, FluidMesher.FACE_DOWN);
        check(bottom.positions()[1] == 8.0f, "stacked bottom belongs to lower cell");
        // Lower side faces run full height (submerged column).
        boolean sawFullSide = false;
        for (PaintedQuad q : quads) {
            if (q.faceDirection() == FluidMesher.FACE_NORTH
                    && q.positions()[7] == 9.0f) {
                sawFullSide = true;
            }
        }
        check(sawFullSide, "lower cell side reaches y=9 (full column)");
    }

    // Fluid against a full opaque cube: no side face toward it.
    private static void fluidNextToOpaque() {
        FakeSection section = new FakeSection();
        section.put(8, 8, 8, fluid(8));
        section.put(9, 8, 8, new CellView(CellKind.FULL_OPAQUE, 1, 0, 0, 0, 0xFFFFFFFF, true));
        List<PaintedQuad> quads = FluidMesher.mesh(section);
        check(quads.size() == 5, "fluid next to opaque faces == 5, got " + quads.size());
        check(countFace(quads, FluidMesher.FACE_EAST) == 0, "no east face into opaque cube");
        check(countFace(quads, FluidMesher.FACE_WEST) == 1, "west face still emitted");

        // Opaque but not a full cube does not occlude.
        FakeSection slab = new FakeSection();
        slab.put(8, 8, 8, fluid(8));
        slab.put(9, 8, 8, new CellView(CellKind.FULL_OPAQUE, 1, 0, 0, 0, 0xFFFFFFFF, false));
        check(countFace(FluidMesher.mesh(slab), FluidMesher.FACE_EAST) == 1,
                "opaque non-cube does not occlude side face");
    }

    // Neighbouring fluid of different depth slopes the shared corners.
    private static void slopeAveraging() {
        FakeSection section = new FakeSection();
        section.put(8, 8, 8, fluid(8)); // surface 15/16 = 0.9375
        section.put(9, 8, 8, fluid(4)); // surface 4/8 = 0.5
        List<PaintedQuad> quads = FluidMesher.mesh(section);
        // Shared edge corners of the deep cell average fluid samples around
        // the corner: (0.9375 + 0.5) / 2 = 0.71875. Far corners stay 0.9375.
        PaintedQuad deepTop = null;
        for (PaintedQuad q : quads) {
            if (q.faceDirection() == FluidMesher.FACE_UP && q.positions()[0] == 8.0f) {
                deepTop = q;
            }
        }
        check(deepTop != null, "deep cell top found");
        float[] p = deepTop.positions();
        // Corner order: (x0,z0) (x0,z1) (x1,z1) (x1,z0); x1 corners are shared.
        check(p[1] == 8.0f + FluidMesher.FULL_SURFACE_HEIGHT, "far corner keeps full height");
        check(p[7] == 8.0f + 0.71875f, "shared corner averaged, got " + p[7]);
        check(p[10] == 8.0f + 0.71875f, "shared corner averaged (2), got " + p[10]);
        // No side face between the two fluid cells.
        check(quads.stream().noneMatch(q -> q.faceDirection() == FluidMesher.FACE_EAST
                        && q.positions()[0] == 9.0f && q.positions()[3] == 9.0f),
                "no internal side face between fluid cells");
    }

    // QuadDraft -> PaintedQuad -> QuadDraft preserves uv/argb/light/paint.
    private static void seamRoundTrip() {
        SurfacePaint paint = SurfacePaint.of(SurfaceKind.CUTOUT)
                .withTintSlot(2).withAlphaCutoff(0.5f).withEmissive(true);
        QuadDraft draft = QuadDraft.builder(paint)
                .normal(0, 0, -1)
                .corner(0, 0.0f, 0.0f, 0.0f, 0.125f, 0.25f, 0xFF112233, 1, 15)
                .corner(1, 1.0f, 0.0f, 0.0f, 0.375f, 0.25f, 0xFF445566, 2, 14)
                .corner(2, 1.0f, 1.0f, 0.0f, 0.375f, 0.5f, 0xFF778899, 3, 13)
                .corner(3, 0.0f, 1.0f, 0.0f, 0.125f, 0.5f, 0xFFAABBCC, 4, 12)
                .build();

        PaintedQuad painted = ModelSeam.toPaintedQuad(draft, 3, 5, 7);
        check(painted.faceDirection() == FluidMesher.FACE_NORTH, "seam face from normal");
        check(painted.paint() == paint, "seam paint instance preserved");
        for (int c = 0; c < 4; c++) {
            check(painted.positions()[c * 3] == draft.x(c) + 3, "seam x offset corner " + c);
            check(painted.positions()[c * 3 + 1] == draft.y(c) + 5, "seam y offset corner " + c);
            check(painted.positions()[c * 3 + 2] == draft.z(c) + 7, "seam z offset corner " + c);
            check(painted.uvs()[c * 2] == draft.u(c), "seam u exact corner " + c);
            check(painted.uvs()[c * 2 + 1] == draft.v(c), "seam v exact corner " + c);
            check(painted.argb()[c] == draft.argb(c), "seam argb exact corner " + c);
            check(painted.light()[c] == draft.light(c), "seam light exact corner " + c);
        }

        QuadDraft back = ModelSeam.toQuadDraft(painted, 3, 5, 7);
        check(back.equals(draft), "seam round-trip QuadDraft equals original");
    }

    // PaintedQuad -> QuadVertexLayout bytes decode back to the same data
    // (within the layout's documented flat-light / fixed-point limits).
    private static void encodeBytes() {
        SurfacePaint paint = SurfacePaint.of(SurfaceKind.TRANSLUCENT).withEmissive(true);
        PaintedQuad quad = new PaintedQuad(
                new float[]{3, 5, 7, 4, 5, 7, 4, 6, 7, 3, 6, 7},
                new float[]{0.125f, 0.25f, 0.375f, 0.25f, 0.375f, 0.5f, 0.125f, 0.5f},
                new int[]{0xFF112233, 0xFF445566, 0xFF778899, 0xFFAABBCC},
                new int[]{1 | (15 << 8), 2 | (14 << 8), 3 | (13 << 8), 4 | (12 << 8)},
                paint, FluidMesher.FACE_NORTH);
        byte[] bytes = ModelSeam.encode(quad);
        check(bytes.length == QuadVertexLayout.QUAD_BYTES, "encoded quad is 128 bytes");
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        for (int c = 0; c < 4; c++) {
            QuadVertexLayout.DecodedVertex v =
                    QuadVertexLayout.decodeVertex(buffer, c * QuadVertexLayout.STRIDE_BYTES);
            check(v.x() == quad.positions()[c * 3], "encoded x exact corner " + c);
            check(v.y() == quad.positions()[c * 3 + 1], "encoded y exact corner " + c);
            check(v.z() == quad.positions()[c * 3 + 2], "encoded z exact corner " + c);
            check(v.u() == quad.uvs()[c * 2], "encoded u exact corner " + c);
            check(v.v() == quad.uvs()[c * 2 + 1], "encoded v exact corner " + c);
            int argb = quad.argb()[c];
            int expectedColour = QuadPaint.packColour(
                    (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
            check(v.colour() == expectedColour, "encoded colour byte-permuted exact corner " + c);
            check(v.blockLight() == 1 && v.skyLight() == 15,
                    "encoded light is flat corner-0 pair, corner " + c);
            check(v.flags() == QuadPaint.FLAG_EMISSIVE, "emissive flag encoded, corner " + c);
            check(v.normalZ() == -1.0f, "encoded normal from faceDirection, corner " + c);
        }
    }

    private static CellView fluid(int eighths) {
        return new CellView(CellKind.FLUID, 100, eighths, 0, 0, 0x803366CC, false);
    }

    private static long countFace(List<PaintedQuad> quads, int face) {
        return quads.stream().filter(q -> q.faceDirection() == face).count();
    }

    private static PaintedQuad onlyFace(List<PaintedQuad> quads, int face) {
        return quads.stream().filter(q -> q.faceDirection() == face).findFirst()
                .orElseThrow(() -> new AssertionError("no quad for face " + face));
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
        System.out.println("ok " + checks + " - " + label);
    }

    /** Sparse fake snapshot: everything AIR (block 3, sky 14) unless put. */
    private static final class FakeSection implements SectionData {
        private final Map<Long, CellView> cells = new HashMap<>();

        void put(int x, int y, int z, CellView cell) {
            cells.put(key(x, y, z), cell);
        }

        @Override
        public CellView cell(int x, int y, int z) {
            return cells.getOrDefault(key(x, y, z),
                    new CellView(CellKind.AIR, 0, 0, 3, 14, 0xFFFFFFFF, false));
        }

        @Override
        public SectionAddress address() {
            return new SectionAddress(0, 0, 0);
        }

        @Override
        public boolean cancelled() {
            return false;
        }

        private static long key(int x, int y, int z) {
            return ((long) (x + 32) << 42) | ((long) (y + 32) << 21) | (z + 32);
        }
    }

    private FluidSeamTest() {
    }

}
