package com.arzh.vexor.client.render.model;

import com.arzh.vexor.client.render.core.LocalQuad;
import com.arzh.vexor.client.render.core.SurfaceKind;

import java.util.ArrayList;
import java.util.List;

/**
 * Plain-Java test harness (no test framework dependency): run {@code main},
 * any failure throws AssertionError. Covers sink emission through the
 * bridge, paint pack/unpack round-trip, UV transform values, draft
 * validation, and draft-to-LocalQuad conversion offsets.
 */
public final class ModelApiTest {

    private static int checks;

    public static void main(String[] args) {
        emitThroughSinkAndBridge();
        paintRoundTrip();
        uvTransforms();
        draftValidation();
        bakeSinkConversion();
        System.out.println("ModelApiTest: all " + checks + " checks passed");
    }

    private static QuadDraft sampleQuad() {
        // Top face of a unit cube, corners in winding order seen from above.
        return QuadDraft.builder(SurfacePaint.of(SurfaceKind.OPAQUE))
                .corner(0, 0f, 1f, 0f, 0f, 0f, 0xFFFFFFFF, 15, 15)
                .corner(1, 0f, 1f, 1f, 0f, 1f, 0xFFFFFFFF, 15, 15)
                .corner(2, 1f, 1f, 1f, 1f, 1f, 0xFFFFFFFF, 15, 15)
                .corner(3, 1f, 1f, 0f, 1f, 0f, 0xFFFFFFFF, 15, 15)
                .build();
    }

    private static void emitThroughSinkAndBridge() {
        ModelBridge bridge = new ModelBridge();
        bridge.register("vexor:test_cube", sink -> {
            sink.accept(sampleQuad());
            sink.accept(sampleQuad().withPaint(
                    SurfacePaint.of(SurfaceKind.CUTOUT).withAlphaCutoff(0.5f)));
        });
        check(bridge.isRegistered("vexor:test_cube"), "registered id lookup");
        check(bridge.registeredIds().equals(java.util.Set.of("vexor:test_cube")), "id snapshot");

        QuadSink.Collecting sink = new QuadSink.Collecting();
        bridge.submitQuadsTo("vexor:test_cube", sink);
        check(sink.size() == 2, "two quads emitted, got " + sink.size());
        QuadView first = sink.quads().get(0);
        check(first.x(2) == 1f && first.y(2) == 1f && first.z(2) == 1f, "corner 2 position");
        check(first.u(2) == 1f && first.v(2) == 1f, "corner 2 uv");
        check(first.light(0) == (15 | (15 << 8)), "packed light");
        check(first.normalY() == 1f && first.normalX() == 0f && first.normalZ() == 0f,
                "derived normal points up");
        check(sink.quads().get(1).paint().kind() == SurfaceKind.CUTOUT, "second quad kind");

        expectThrows(IllegalStateException.class,
                () -> bridge.register("vexor:test_cube", s -> { }), "duplicate registration");
        expectThrows(IllegalArgumentException.class,
                () -> bridge.submitQuadsTo("vexor:missing", sink), "unknown id emit");
        expectThrows(IllegalArgumentException.class,
                () -> bridge.register("NoNamespace", s -> { }), "bad id rejected");
        expectThrows(IllegalArgumentException.class,
                () -> bridge.register("vexor:Bad Path", s -> { }), "bad path rejected");
    }

    private static void paintRoundTrip() {
        for (SurfaceKind kind : SurfaceKind.values()) {
            for (SurfacePaint.ShadeStyle shade : SurfacePaint.ShadeStyle.values()) {
                SurfacePaint paint = SurfacePaint.of(kind)
                        .withShade(shade)
                        .withEmissive(true)
                        .withTintSlot(3)
                        .withAlphaCutoff(0.5f);
                SurfacePaint restored = SurfacePaint.unpack(paint.packToLong());
                check(restored.kind() == kind, "round-trip kind " + kind);
                check(restored.shade() == shade, "round-trip shade " + shade);
                check(restored.selfLit(), "round-trip emissive");
                check(restored.tintSlot() == 3, "round-trip tint slot");
                // 0.5 quantises to 128/255 in 8 bits.
                check(Math.abs(restored.alphaCutoff() - 128f / 255f) < 1e-6f,
                        "round-trip alpha cutoff quantised, got " + restored.alphaCutoff());
            }
        }
        SurfacePaint plain = SurfacePaint.of(SurfaceKind.OPAQUE);
        check(SurfacePaint.unpack(plain.packToLong()).equals(plain), "plain paint exact round-trip");
        check(plain.tintSlot() == SurfacePaint.NO_TINT, "default no tint");

        expectThrows(IllegalArgumentException.class,
                () -> plain.withTintSlot(SurfacePaint.MAX_TINT_SLOT + 1), "tint slot too large");
        expectThrows(IllegalArgumentException.class,
                () -> plain.withAlphaCutoff(1.5f), "alpha cutoff out of range");
        expectThrows(IllegalArgumentException.class,
                () -> SurfacePaint.unpack(1L << 40), "reserved bits rejected");
    }

    private static void uvTransforms() {
        QuadDraft quad = sampleQuad();
        // Corner UVs: c0 (0,0), c1 (0,1), c2 (1,1), c3 (1,0).

        QuadDraft rotated = QuadTransforms.rotateUv(quad, 1);
        // Clockwise: (u,v) -> (1-v, u). c0 (0,0)->(1,0); c1 (0,1)->(0,0);
        // c2 (1,1)->(0,1); c3 (1,0)->(1,1).
        checkUv(rotated, 0, 1f, 0f);
        checkUv(rotated, 1, 0f, 0f);
        checkUv(rotated, 2, 0f, 1f);
        checkUv(rotated, 3, 1f, 1f);
        check(rotated.x(2) == quad.x(2) && rotated.normalY() == 1f,
                "rotation leaves geometry alone");

        QuadDraft rotatedBack = QuadTransforms.rotateUv(rotated, -1);
        check(rotatedBack.equals(quad), "rotate +1 then -1 is identity");
        check(QuadTransforms.rotateUv(quad, 4).equals(quad), "rotate 4 is identity");
        check(QuadTransforms.rotateUv(quad, 5).equals(rotated), "rotate 5 == rotate 1");

        QuadDraft half = QuadTransforms.rotateUv(quad, 2);
        checkUv(half, 0, 1f, 1f);
        checkUv(half, 2, 0f, 0f);

        QuadDraft flipH = QuadTransforms.flipUvHorizontal(quad);
        checkUv(flipH, 0, 1f, 0f);
        checkUv(flipH, 2, 0f, 1f);
        check(QuadTransforms.flipUvHorizontal(flipH).equals(quad), "flip H twice is identity");

        QuadDraft flipV = QuadTransforms.flipUvVertical(quad);
        checkUv(flipV, 0, 0f, 1f);
        checkUv(flipV, 2, 1f, 0f);
        check(QuadTransforms.flipUvVertical(flipV).equals(quad), "flip V twice is identity");

        // Non-unit UVs rotate about the sprite centre, unclamped.
        QuadDraft wide = QuadDraft.builder(SurfacePaint.of(SurfaceKind.OPAQUE))
                .corner(0, 0f, 0f, 0f, 0.25f, 0f, 0xFFFFFFFF, 0, 0)
                .corner(1, 0f, 0f, 1f, 0.25f, 0.5f, 0xFFFFFFFF, 0, 0)
                .corner(2, 1f, 0f, 1f, 0.75f, 0.5f, 0xFFFFFFFF, 0, 0)
                .corner(3, 1f, 0f, 0f, 0.75f, 0f, 0xFFFFFFFF, 0, 0)
                .build();
        QuadDraft wideRotated = QuadTransforms.rotateUv(wide, 1);
        checkUv(wideRotated, 0, 1f, 0.25f);   // (0.25, 0) -> (1, 0.25)
        checkUv(wideRotated, 2, 0.5f, 0.75f); // (0.75, 0.5) -> (0.5, 0.75)
    }

    private static void draftValidation() {
        SurfacePaint paint = SurfacePaint.of(SurfaceKind.OPAQUE);
        expectThrows(IllegalArgumentException.class, () ->
                QuadDraft.builder(paint)
                        .corner(0, 5f, 0f, 0f, 0f, 0f, 0xFFFFFFFF, 0, 0),
                "position beyond block-local range rejected");
        expectThrows(IllegalArgumentException.class, () ->
                QuadDraft.builder(paint)
                        .corner(0, Float.NaN, 0f, 0f, 0f, 0f, 0xFFFFFFFF, 0, 0),
                "NaN position rejected");
        expectThrows(IllegalArgumentException.class, () ->
                QuadDraft.builder(paint)
                        .corner(0, 0f, 0f, 0f, 0f, 0f, 0xFFFFFFFF, 16, 0),
                "light above 15 rejected");
        expectThrows(IllegalStateException.class, () ->
                QuadDraft.builder(paint)
                        .corner(0, 0f, 0f, 0f, 0f, 0f, 0xFFFFFFFF, 0, 0)
                        .build(),
                "missing corners rejected");
    }

    private static void bakeSinkConversion() {
        List<LocalQuad> converted = new ArrayList<>();
        BakeQuadSink sink = new BakeQuadSink(
                SectionLocalQuadFactory.INSTANCE, converted::add, 3, 4, 5);
        sink.accept(sampleQuad());
        check(sink.acceptedCount() == 1, "bake sink count");
        LocalQuad local = converted.get(0);
        // Block-local corner 2 is (1,1,1); block offset (3,4,5) -> (4,5,6).
        check(local.x(2) == 4f && local.y(2) == 5f && local.z(2) == 6f,
                "section-local conversion, got (" + local.x(2) + "," + local.y(2)
                        + "," + local.z(2) + ")");
        check(local.surface() == SurfaceKind.OPAQUE, "converted surface kind");
        expectThrows(IllegalArgumentException.class, () ->
                new BakeQuadSink(SectionLocalQuadFactory.INSTANCE, converted::add, 16, 0, 0),
                "block offset beyond section rejected");
    }

    private static void checkUv(QuadView quad, int corner, float expectedU, float expectedV) {
        check(quad.u(corner) == expectedU && quad.v(corner) == expectedV,
                "uv corner " + corner + " expected (" + expectedU + "," + expectedV
                        + ") got (" + quad.u(corner) + "," + quad.v(corner) + ")");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }

    private static void expectThrows(Class<? extends Throwable> type, Runnable action, String label) {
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
}
