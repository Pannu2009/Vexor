package com.arzh.chronicx.lanec.bridge;

/**
 * Material as described by an external plugin, in plain values.
 * blendName is the plugin's own naming ("solid", "cutout", "translucent",
 * or anything else); customShaderId is non-null when the plugin asked for a
 * shader material ChronicX v1 cannot honour (geometry is kept, see bridge).
 */
public record ExternalMaterial(String blendName, boolean emissive, boolean diffuseShade,
                               int tintIndex, String customShaderId) {
    public static ExternalMaterial plain(String blendName) {
        return new ExternalMaterial(blendName, false, true, -1, null);
    }
}
