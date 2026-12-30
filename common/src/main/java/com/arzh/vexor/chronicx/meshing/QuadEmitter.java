/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.4-4.5.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

/**
 * Shared tail of model and fluid meshing: combine authored geometry with
 * lighting and tint into an {@link EmittedQuad}. Vertex colour is
 * tint x directional shade x AO; light stays in its own channels.
 */
final class QuadEmitter {

    private QuadEmitter() {
    }

    static EmittedQuad emit(int cellX, int cellY, int cellZ, ModelLayer layer,
                            int spriteId, Direction facing, boolean doubleSided,
                            float[] positions, float[] uvs,
                            FaceLighting.Result lighting, int tintArgb) {
        float tintR = ((tintArgb >> 16) & 0xFF) / 255f;
        float tintG = ((tintArgb >> 8) & 0xFF) / 255f;
        float tintB = (tintArgb & 0xFF) / 255f;
        float tintA = ((tintArgb >>> 24) & 0xFF) / 255f;

        float[] colours = new float[16];
        float[] block = new float[4];
        float[] sky = new float[4];
        for (int i = 0; i < 4; i++) {
            float mul = lighting.shade() * lighting.aoFactor(i);
            colours[i * 4] = tintR * mul;
            colours[i * 4 + 1] = tintG * mul;
            colours[i * 4 + 2] = tintB * mul;
            colours[i * 4 + 3] = tintA;
            block[i] = lighting.blockLight(i);
            sky[i] = lighting.skyLight(i);
        }
        return new EmittedQuad(cellX, cellY, cellZ, layer, spriteId, facing,
                doubleSided, lighting.flipDiagonal(),
                positions, uvs, colours, block, sky);
    }

    static int tintFor(TintSource tints, int x, int y, int z, int tintIndex) {
        if (tintIndex < 0) {
            return 0xFFFFFFFF;
        }
        return tints.tintArgb(x, y, z, tintIndex);
    }
}
