package com.arzh.chronicx.lanec.bridge;

import java.util.Arrays;

/** Normalised ChronicX quad produced by the bridge. Light is packed (sky<<4)|block. */
public record BridgeQuad(Layer layer, float[] positions, float[] uvs, int[] argb,
                         int[] packedLight, int cullFace, boolean emissive,
                         boolean diffuseShade, int tintIndex,
                         double[] normal, double[] centroid, boolean degenerate) {
    public enum Layer { SOLID, CUTOUT, TRANSLUCENT }
    public BridgeQuad {
        positions = positions.clone(); uvs = uvs.clone(); argb = argb.clone();
        packedLight = packedLight.clone(); normal = normal.clone(); centroid = centroid.clone();
    }
    @Override public float[] positions() { return positions.clone(); }
    @Override public float[] uvs() { return uvs.clone(); }
    @Override public int[] argb() { return argb.clone(); }
    @Override public int[] packedLight() { return packedLight.clone(); }
    @Override public double[] normal() { return normal.clone(); }
    @Override public double[] centroid() { return centroid.clone(); }
    public double centroidDistanceSq(double cx, double cy, double cz) {
        double dx = centroid[0] - cx, dy = centroid[1] - cy, dz = centroid[2] - cz;
        return dx * dx + dy * dy + dz * dz;
    }
    @Override public String toString() {
        return "BridgeQuad[" + layer + ", centroid=" + Arrays.toString(centroid)
                + ", degenerate=" + degenerate + "]";
    }
}
