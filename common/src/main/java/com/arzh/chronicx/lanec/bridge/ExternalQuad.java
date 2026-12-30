package com.arzh.chronicx.lanec.bridge;

import java.util.Arrays;
import java.util.Objects;

/**
 * Port DTO describing one quad as an external renderer plugin would hand it
 * over, expressed in ChronicX's own terms. This is deliberately NOT any
 * third-party API type: a host adapter (integration lane, compiled against
 * the public API it bridges) fills this in; the bridge below never sees
 * that API. Arrays are defensively copied; lengths are checked by the
 * bridge so malformed input becomes a counted warning, not a crash.
 */
public record ExternalQuad(float[] positions, float[] uvs, int[] argb,
                           int[] skyLight, int[] blockLight,
                           int cullFace, ExternalMaterial material) {
    public ExternalQuad {
        positions = positions == null ? null : positions.clone();
        uvs = uvs == null ? null : uvs.clone();
        argb = argb == null ? null : argb.clone();
        skyLight = skyLight == null ? null : skyLight.clone();
        blockLight = blockLight == null ? null : blockLight.clone();
        Objects.requireNonNull(material, "material");
    }
    @Override public float[] positions() { return positions == null ? null : positions.clone(); }
    @Override public float[] uvs() { return uvs == null ? null : uvs.clone(); }
    @Override public int[] argb() { return argb == null ? null : argb.clone(); }
    @Override public int[] skyLight() { return skyLight == null ? null : skyLight.clone(); }
    @Override public int[] blockLight() { return blockLight == null ? null : blockLight.clone(); }
    @Override public String toString() {
        return "ExternalQuad[cullFace=" + cullFace + ", material=" + material
                + ", pos=" + Arrays.toString(positions) + "]";
    }
}
