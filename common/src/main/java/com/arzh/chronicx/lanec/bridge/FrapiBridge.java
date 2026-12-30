package com.arzh.chronicx.lanec.bridge;

import java.util.*;

/**
 * Translation core of the external-renderer (FRAPI-style) bridge, written
 * from public API behaviour only: a plugin emits quads with a material;
 * ChronicX normalises them into its own layers. Rules:
 *  - never drop geometry silently: unusable quads are counted + warned;
 *  - unknown blend names and custom shader materials fall back to the
 *    nearest supported behaviour, geometry kept, warning rate-limited;
 *  - light is clamped to 0..15 and repacked (sky<<4)|block;
 *  - degenerate quads are kept with an up normal, flagged, not NaN;
 *  - output is grouped solid -> cutout -> translucent, translucent stable
 *    back-to-front by centroid distance to the camera.
 * The host adapter that talks to any real external API is integration work
 * and is not in this lane; this class has no third-party dependency.
 */
public final class FrapiBridge {
    public enum Route { BRIDGE, BUILTIN }
    public record Selection(Route route, String reason) {}

    /** Absence of the external API is normal, not an error: built-in serves. */
    public static Selection select(boolean apiPresent, boolean rendererRegistered) {
        if (!apiPresent) return new Selection(Route.BUILTIN, "external renderer API absent");
        if (!rendererRegistered) return new Selection(Route.BUILTIN, "no external renderer registered");
        return new Selection(Route.BRIDGE, "external renderer available");
    }

    public record Result(List<BridgeQuad> quads, int dropped, int degenerate,
                         Map<BridgeQuad.Layer, Integer> byLayer) {
        public int accepted() { return quads.size(); }
    }

    private final WarningLimiter warnings = new WarningLimiter();
    public WarningLimiter warnings() { return warnings; }

    public Result translate(List<ExternalQuad> input, double camX, double camY, double camZ) {
        Objects.requireNonNull(input);
        List<BridgeQuad> solid = new ArrayList<>(), cutout = new ArrayList<>(), translucent = new ArrayList<>();
        int dropped = 0, degenerate = 0;
        for (ExternalQuad q : input) {
            BridgeQuad b = convert(q);
            if (b == null) { dropped++; continue; }
            if (b.degenerate()) degenerate++;
            switch (b.layer()) {
                case SOLID -> solid.add(b);
                case CUTOUT -> cutout.add(b);
                case TRANSLUCENT -> translucent.add(b);
            }
        }
        // List.sort is stable: equal distances keep emission order.
        translucent.sort(Comparator.comparingDouble(
                (BridgeQuad b) -> b.centroidDistanceSq(camX, camY, camZ)).reversed());
        List<BridgeQuad> out = new ArrayList<>(solid.size() + cutout.size() + translucent.size());
        out.addAll(solid); out.addAll(cutout); out.addAll(translucent);
        Map<BridgeQuad.Layer, Integer> byLayer = new EnumMap<>(BridgeQuad.Layer.class);
        byLayer.put(BridgeQuad.Layer.SOLID, solid.size());
        byLayer.put(BridgeQuad.Layer.CUTOUT, cutout.size());
        byLayer.put(BridgeQuad.Layer.TRANSLUCENT, translucent.size());
        return new Result(List.copyOf(out), dropped, degenerate, Map.copyOf(byLayer));
    }

    private BridgeQuad convert(ExternalQuad q) {
        float[] pos = q.positions(), uv = q.uvs();
        int[] argb = q.argb(), sky = q.skyLight(), block = q.blockLight();
        if (pos == null || pos.length != 12 || uv == null || uv.length != 8
                || argb == null || argb.length != 4
                || sky == null || sky.length != 4 || block == null || block.length != 4) {
            warnings.warn("bad-arrays", "bridge: quad with malformed vertex arrays dropped");
            return null;
        }
        for (float v : pos) if (!Float.isFinite(v)) {
            warnings.warn("non-finite-pos", "bridge: quad with non-finite position dropped");
            return null;
        }
        for (float v : uv) if (!Float.isFinite(v)) {
            warnings.warn("non-finite-uv", "bridge: quad with non-finite UV dropped");
            return null;
        }
        ExternalMaterial m = q.material();
        BridgeQuad.Layer layer = layerFor(m.blendName());
        if (m.customShaderId() != null && !m.customShaderId().isBlank())
            warnings.warn("shader:" + m.customShaderId(),
                    "bridge: custom shader material '" + m.customShaderId()
                            + "' not supported in v1; geometry kept with standard material");
        int tint = m.tintIndex();
        if (tint < -1) {
            warnings.warn("bad-tint", "bridge: tint index " + tint + " treated as none");
            tint = -1;
        }
        int cull = q.cullFace();
        if (cull < -1 || cull > 5) {
            warnings.warn("bad-cull", "bridge: cull face " + cull + " treated as none");
            cull = -1;
        }
        int[] packed = new int[4];
        for (int i = 0; i < 4; i++)
            packed[i] = (clampLight(sky[i]) << 4) | clampLight(block[i]);

        double[] centroid = new double[3];
        for (int i = 0; i < 4; i++)
            for (int a = 0; a < 3; a++) centroid[a] += pos[i * 3 + a] / 4.0;

        // Normal from the two diagonals; degenerate -> up, flagged.
        double[] d1 = {pos[6] - pos[0], pos[7] - pos[1], pos[8] - pos[2]};
        double[] d2 = {pos[9] - pos[3], pos[10] - pos[4], pos[11] - pos[5]};
        double[] n = {d1[1] * d2[2] - d1[2] * d2[1],
                      d1[2] * d2[0] - d1[0] * d2[2],
                      d1[0] * d2[1] - d1[1] * d2[0]};
        double len = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        boolean degenerate = !(len > 1e-9);
        double[] normal = degenerate ? new double[]{0, 1, 0}
                : new double[]{n[0] / len, n[1] / len, n[2] / len};

        return new BridgeQuad(layer, pos, uv, argb, packed, cull,
                m.emissive(), m.diffuseShade(), tint, normal, centroid, degenerate);
    }

    private BridgeQuad.Layer layerFor(String blendName) {
        String name = blendName == null ? "" : blendName.trim().toLowerCase(Locale.ROOT);
        return switch (name) {
            case "solid", "default", "opaque", "" -> BridgeQuad.Layer.SOLID;
            case "cutout", "cutout_mipped", "alpha_test" -> BridgeQuad.Layer.CUTOUT;
            case "translucent", "transparent", "blend" -> BridgeQuad.Layer.TRANSLUCENT;
            default -> {
                warnings.warn("blend:" + name,
                        "bridge: unknown blend mode '" + blendName + "' mapped to solid; geometry kept");
                yield BridgeQuad.Layer.SOLID;
            }
        };
    }

    private static int clampLight(int v) { return Math.max(0, Math.min(15, v)); }
}
