package com.arzh.vexor.chronicx.gl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The chunk-terrain program: own GLSL (shaders/chunk.vert, chunk.frag,
 * evolved from the Phase 1 lane-5 shaders) plus the uniform block that
 * feeds it. One source, three variants via preprocessor defines:
 * <ul>
 *   <li>{@link Variant#OPAQUE} — no discard, fog on.</li>
 *   <li>{@link Variant#CUTOUT} — {@code CHRONICX_CUTOUT}: discard texels
 *       below uAlphaCutoff (leaves, fences, cross-shaped plants).</li>
 *   <li>{@link Variant#TRANSLUCENT} — no discard; pair with
 *       {@link RenderState#TRANSLUCENT} and back-to-front batch order.</li>
 * </ul>
 * Uniform names are constants here and spelled identically in the GLSL;
 * the test suite cross-checks the two so a rename on one side fails loudly
 * instead of silently rendering black.
 */
public final class ChunkShader {

    public enum Variant {
        OPAQUE(new String[0]),
        CUTOUT(new String[]{"CHRONICX_CUTOUT"}),
        TRANSLUCENT(new String[]{"CHRONICX_TRANSLUCENT"});
        final String[] defines;
        Variant(String[] defines) { this.defines = defines; }
    }

    // Uniform names — must match shaders/chunk.vert and chunk.frag exactly.
    public static final String U_MVP = "uModelViewProjection";
    public static final String U_CHUNK_OFFSET = "uChunkOffset";
    public static final String U_CAMERA = "uCameraPosition";
    public static final String U_ATLAS = "uAtlas";
    public static final String U_ALPHA_CUTOFF = "uAlphaCutoff";
    public static final String U_AMBIENT = "uAmbient";
    public static final String U_SKY_BRIGHTNESS = "uSkyBrightness";
    public static final String U_FOG_COLOR = "uFogColor";
    public static final String U_FOG_START = "uFogStart";
    public static final String U_FOG_END = "uFogEnd";

    /** Per-frame / per-pass uniform values. Plain fields; set then apply. */
    public static final class Uniforms {
        public float[] modelViewProjection = new float[16];
        public float chunkOffsetX, chunkOffsetY, chunkOffsetZ;
        public float cameraX, cameraY, cameraZ;
        public int atlasTextureUnit = 0;
        public float alphaCutoff = 0.5f;
        public float ambient = 0.08f;
        public float skyBrightness = 1.0f;
        public float fogR = 0.7f, fogG = 0.8f, fogB = 0.9f;
        public float fogStart = 96f, fogEnd = 160f;

        void applyTo(ShaderProgram program) {
            program.setMat4(U_MVP, modelViewProjection);
            program.setVec3(U_CHUNK_OFFSET, chunkOffsetX, chunkOffsetY, chunkOffsetZ);
            program.setVec3(U_CAMERA, cameraX, cameraY, cameraZ);
            program.setInt(U_ATLAS, atlasTextureUnit);
            program.setFloat(U_ALPHA_CUTOFF, alphaCutoff);
            program.setFloat(U_AMBIENT, ambient);
            program.setFloat(U_SKY_BRIGHTNESS, skyBrightness);
            program.setVec3(U_FOG_COLOR, fogR, fogG, fogB);
            program.setFloat(U_FOG_START, fogStart);
            program.setFloat(U_FOG_END, fogEnd);
        }
    }

    private final ShaderProgram program;
    private final Variant variant;

    private ChunkShader(ShaderProgram program, Variant variant) {
        this.program = program; this.variant = variant;
    }

    /** Compile from source strings (tests, embedded resources, hot reload). */
    public static ChunkShader compile(Gl gl, Variant variant, String vertexSource, String fragmentSource) {
        if (variant == null) throw new IllegalArgumentException("variant is required");
        String vs = ShaderProgram.withDefines(vertexSource, variant.defines);
        String fs = ShaderProgram.withDefines(fragmentSource, variant.defines);
        return new ChunkShader(
                ShaderProgram.compile(gl, "chunk-" + variant.name().toLowerCase(), vs, fs), variant);
    }

    /** Compile from files on disk (dev loop; in-jar loading is the host's job). */
    public static ChunkShader compileFromFiles(Gl gl, Variant variant, Path vert, Path frag) throws IOException {
        return compile(gl, variant,
                Files.readString(vert, StandardCharsets.UTF_8),
                Files.readString(frag, StandardCharsets.UTF_8));
    }

    /** Compile from classpath resources, e.g. "/chronicx/shaders/chunk.vert". */
    public static ChunkShader compileFromClasspath(Gl gl, Variant variant,
                                                   String vertResource, String fragResource) throws IOException {
        return compile(gl, variant, readResource(vertResource), readResource(fragResource));
    }

    private static String readResource(String resource) throws IOException {
        try (InputStream in = ChunkShader.class.getResourceAsStream(resource)) {
            if (in == null) throw new IOException("shader resource not found: " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public Variant variant() { return variant; }
    public ShaderProgram program() { return program; }

    /** Bind the program, point the atlas sampler at its unit, upload uniforms. */
    public void bind(Gl gl, int atlasTexture, Uniforms uniforms) {
        if (uniforms == null) throw new IllegalArgumentException("uniforms are required");
        program.use();
        gl.activeTexture(Gl.TEXTURE0 + uniforms.atlasTextureUnit);
        gl.bindTexture(Gl.TEXTURE_2D, atlasTexture);
        uniforms.applyTo(program);
    }

    public void close() { program.close(); }
}
