/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec section 4.3.
 * Written from the ChronicX behaviour spec and general knowledge
 * (splitmix64-style integer hashing). */
package com.arzh.vexor.chronicx.meshing;

/**
 * Position-seeded model-variant selection: the same world position always
 * picks the same variant, across re-meshes and reloads, so a block never
 * changes appearance because its section was rebuilt. The host passes
 * world coordinates (section origin plus local cell) and a per-block salt.
 */
public final class DeterministicVariant {

    private DeterministicVariant() {
    }

    /** Variant index in {@code [0, count)} for a world position. */
    public static int pickIndex(int worldX, int worldY, int worldZ, int count, long salt) {
        if (count <= 0) {
            throw new IllegalArgumentException("count must be positive: " + count);
        }
        long h = salt;
        h = mix(h ^ (worldX * 0x9E3779B97F4A7C15L));
        h = mix(h ^ (worldY * 0xC2B2AE3D27D4EB4FL));
        h = mix(h ^ (worldZ * 0x165667B19E3779F9L));
        return (int) Long.remainderUnsigned(h, count);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
