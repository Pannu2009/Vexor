package com.arzh.vexor.chronicx.frapi;

import com.arzh.chronicx.frapi.QuadData;
import com.arzh.chronicx.lanec.bridge.BridgeQuad;
import com.arzh.chronicx.lanec.bridge.ExternalMaterial;
import com.arzh.chronicx.lanec.bridge.ExternalQuad;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts between FFAPI quad types and the chronicx bridge DTOs
 * ({@link ExternalQuad} in, {@link BridgeQuad} out). This is the only
 * place FFAPI vertex/material semantics are interpreted:
 *
 * <ul>
 *   <li>FFAPI {@code QuadView.color} is ABGR (1.21+ convention);
 *       chronicx DTOs carry ARGB, so red/blue are swapped both ways.</li>
 *   <li>FFAPI {@code lightmap} is vanilla-packed
 *       {@code (sky << 20) | (block << 4)}; the bridge wants separate
 *       sky/block arrays and repacks them itself.</li>
 *   <li>Cull face: {@code null} becomes -1, otherwise the vanilla
 *       3D data value (DOWN=0 .. EAST=5), matching the bridge range.</li>
 *   <li>Material: blend mode name is passed through as a plain string
 *       for the bridge to classify; emissive passes through;
 *       {@code diffuseShade = !disableDiffuse}; tint index is -1 when
 *       the material disables the color index. FFAPI materials carry no
 *       custom-shader id, so that field is always null from here.</li>
 * </ul>
 *
 * <p>Only load this class after {@link FfapiPresence#isApiPresent()}.
 * Own code for Vexor 26.20 ChronicX observe-mode integration.
 */
public final class FfapiQuadConverter {

    private FfapiQuadConverter() { }

    // ---- FFAPI -> bridge DTO ------------------------------------------------

    public static ExternalQuad fromQuadView(QuadView quad) {
        float[] positions = new float[12];
        float[] uvs = new float[8];
        int[] argb = new int[4];
        int[] sky = new int[4];
        int[] block = new int[4];
        for (int i = 0; i < 4; i++) {
            positions[i * 3] = quad.x(i);
            positions[i * 3 + 1] = quad.y(i);
            positions[i * 3 + 2] = quad.z(i);
            uvs[i * 2] = quad.u(i);
            uvs[i * 2 + 1] = quad.v(i);
            argb[i] = abgrToArgb(quad.color(i));
            int lightmap = quad.lightmap(i);
            sky[i] = (lightmap >> 20) & 0xF;
            block[i] = (lightmap >> 4) & 0xF;
        }
        RenderMaterial material = quad.material();
        int tint = material != null && material.disableColorIndex()
                ? -1 : quad.colorIndex();
        ExternalMaterial external = new ExternalMaterial(
                blendName(material == null ? null : material.blendMode()),
                material != null && material.emissive(),
                material == null || !material.disableDiffuse(),
                tint,
                null);
        Direction cull = quad.cullFace();
        return new ExternalQuad(positions, uvs, argb, sky, block,
                cull == null ? -1 : cull.get3DDataValue(), external);
    }

    public static List<ExternalQuad> fromMesh(Mesh mesh) {
        List<ExternalQuad> out = new ArrayList<>();
        mesh.forEach(quad -> out.add(fromQuadView(quad)));
        return out;
    }

    /** Plain blend naming the bridge classifier understands. */
    static String blendName(BlendMode blend) {
        if (blend == null) {
            return "default";
        }
        return switch (blend) {
            case DEFAULT -> "default";
            case SOLID -> "solid";
            case CUTOUT -> "cutout";
            case CUTOUT_MIPPED -> "cutout_mipped";
            case TRANSLUCENT -> "translucent";
        };
    }

    // ---- chronicx frapi model -> bridge DTO -----------------------------------

    /** Lets chronicx-native emitters feed the same bridge as FFAPI plugins. */
    public static ExternalQuad fromQuadData(QuadData quad) {
        float[] positions = new float[12];
        float[] uvs = new float[8];
        int[] argb = new int[4];
        int[] sky = new int[4];
        int[] block = new int[4];
        for (int i = 0; i < 4; i++) {
            positions[i * 3] = quad.x(i);
            positions[i * 3 + 1] = quad.y(i);
            positions[i * 3 + 2] = quad.z(i);
            uvs[i * 2] = quad.u(i);
            uvs[i * 2 + 1] = quad.v(i);
            argb[i] = quad.color(i);
            sky[i] = QuadData.skyLight(quad.light(i));
            block[i] = QuadData.blockLight(quad.light(i));
        }
        ExternalMaterial material = new ExternalMaterial(
                quad.blendMode().name().toLowerCase(),
                quad.material().emissive(),
                quad.material().diffuseShade(),
                quad.material().tintIndex(),
                null);
        return new ExternalQuad(positions, uvs, argb, sky, block,
                quad.cullFace(), material);
    }

    // ---- bridge output -> FFAPI emitter ---------------------------------------

    /**
     * Emits one normalised bridge quad into an FFAPI emitter, for hosts
     * that hand geometry back to an FFAPI consumer. Material is resolved
     * through the registered renderer's finder; returns false (emitting
     * nothing) when no renderer is registered, so callers can fall back
     * to the built-in path instead of crashing.
     */
    public static boolean emitTo(BridgeQuad quad, QuadEmitter emitter) {
        Renderer renderer = RendererAccess.INSTANCE.getRenderer();
        if (renderer == null) {
            return false;
        }
        RenderMaterial material = renderer.materialFinder()
                .blendMode(switch (quad.layer()) {
                    case SOLID -> BlendMode.SOLID;
                    case CUTOUT -> BlendMode.CUTOUT;
                    case TRANSLUCENT -> BlendMode.TRANSLUCENT;
                })
                .emissive(quad.emissive())
                .disableDiffuse(!quad.diffuseShade())
                .disableColorIndex(quad.tintIndex() < 0)
                .find();

        float[] positions = quad.positions();
        float[] uvs = quad.uvs();
        int[] argb = quad.argb();
        int[] packedLight = quad.packedLight();
        double[] normal = quad.normal();
        for (int i = 0; i < 4; i++) {
            emitter.pos(i, positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2]);
            emitter.uv(i, uvs[i * 2], uvs[i * 2 + 1]);
            emitter.color(i, argbToAbgr(argb[i]));
            int sky = (packedLight[i] >> 4) & 0xF;
            int block = packedLight[i] & 0xF;
            emitter.lightmap(i, (sky << 20) | (block << 4));
            emitter.normal(i, (float) normal[0], (float) normal[1], (float) normal[2]);
        }
        emitter.cullFace(quad.cullFace() < 0
                ? null : Direction.from3DDataValue(quad.cullFace()));
        emitter.nominalFace(quad.cullFace() < 0
                ? null : Direction.from3DDataValue(quad.cullFace()));
        emitter.colorIndex(Math.max(0, quad.tintIndex()));
        emitter.material(material);
        emitter.emit();
        return true;
    }

    // ---- colour packing ---------------------------------------------------------

    /** ABGR <-> ARGB is its own inverse: swap red and blue, keep alpha/green. */
    static int abgrToArgb(int abgr) {
        return (abgr & 0xFF00FF00)
                | ((abgr & 0x000000FF) << 16)
                | ((abgr >> 16) & 0x000000FF);
    }

    static int argbToAbgr(int argb) {
        return abgrToArgb(argb);
    }
}
