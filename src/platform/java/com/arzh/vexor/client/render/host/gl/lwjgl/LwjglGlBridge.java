package com.arzh.vexor.client.render.host.gl.lwjgl;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.draw.SectionTransform;
import com.arzh.vexor.client.render.host.gl.DrawExecutor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL33C.*;

/**
 * COMPILE-UNVERIFIED — READ BEFORE TRUSTING THIS FILE.
 *
 * <p>There is no LWJGL jar in the pure-Java workspace this was written in,
 * so this class has never been compiled against real LWJGL and never run
 * against a GL context. It lives in the separate {@code src/platform/java}
 * source root precisely so the pure compile (core/draw/host.gl + tests)
 * excludes it. It was written against the LWJGL 3 {@code GL33C} API
 * surface from the OpenGL 3.3 specification: method names and constants
 * below are standard GL terms as LWJGL exposes them. First integration
 * step is to compile it against the LWJGL version the game ships and fix
 * whatever binding differences appear; second is a boot test. Until both
 * happen, treat every GL call sequence here as a design, not a result.
 * (A throwaway stub with the same signatures was used locally only to
 * catch plain Java syntax/type errors; that proves nothing about the real
 * binding.)
 *
 * <h2>What it does</h2>
 * Implements {@link GlBridge} over OpenGL 3.3 core:
 * <ul>
 *   <li>buffers: {@code glGenBuffers} + {@code glBufferData} sized once,
 *       {@code glBufferSubData} for writes. Buffers created here are
 *       terrain vertex arena buffers; each gets its own VAO describing
 *       {@link QuadVertexLayout} (7 attributes, offsets from the layout
 *       class, integer attributes via {@code glVertexAttribIPointer} so
 *       the shader's ivec3/uint/uvec2 inputs receive raw integers);</li>
 *   <li>one shared quad index buffer, grown on demand, holding for quad i
 *       the indices 4i, 4i+1, 4i+2, 4i, 4i+2, 4i+3 (the 0,1,2 / 0,2,3
 *       pattern). Draws are {@code glDrawElementsBaseVertex} with
 *       baseVertex = firstVertex, so one index buffer serves every
 *       section range in the arena;</li>
 *   <li>fences: {@code glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)},
 *       polled with {@code glClientWaitSync(sync, 0, 0)} — timeout zero,
 *       never blocks the render thread;</li>
 *   <li>terrain shader program built from the {@code vexor_terrain}
 *       vertex/fragment sources, with cached uniform locations, an
 *       origin setter matching {@link DrawExecutor.OriginSetter}, a pass
 *       listener matching {@link DrawExecutor.PassListener}, and a texture
 *       bind hook for the atlas.</li>
 * </ul>
 *
 * <h2>Contract with the host</h2>
 * All methods must be called on the render thread with a current GL 3.3+
 * core context. Handles returned to callers are this class's own ints
 * (never 0, never raw GL ids), so pure code cannot accidentally depend on
 * GL object naming. Frame setup the host still owns: framebuffer, viewport,
 * clear, depth test enable, and restoring whatever GL state the game
 * expects after VEXOR draws (this class changes blend/depth-mask/program/
 * VAO/texture-unit-0 state and does not restore it).
 */
public final class LwjglGlBridge implements GlBridge, AutoCloseable {

    /** Classpath location of the terrain shaders in the resources tree. */
    public static final String VERTEX_SHADER_RESOURCE =
            "/assets/vexor/shaders/core/vexor_terrain.vsh";
    public static final String FRAGMENT_SHADER_RESOURCE =
            "/assets/vexor/shaders/core/vexor_terrain.fsh";

    /** First index-buffer size, in quads; doubles when a draw needs more. */
    private static final int INITIAL_INDEX_QUADS = 4096;

    private static final class BufferState {
        final int glBufferId;
        final int vaoId;
        final int capacityBytes;

        BufferState(int glBufferId, int vaoId, int capacityBytes) {
            this.glBufferId = glBufferId;
            this.vaoId = vaoId;
            this.capacityBytes = capacityBytes;
        }
    }

    private final Map<Integer, BufferState> buffers = new HashMap<>();
    private final Map<Integer, Long> fences = new HashMap<>(); // token -> sync handle
    private final Map<String, Integer> uniformLocations = new HashMap<>();
    private int nextBufferHandle = 1;
    private int nextFenceToken = 1;

    private int indexBufferId;       // 0 until first use
    private int indexCapacityQuads;  // quads the index buffer can address

    private int programId;           // 0 until createTerrainProgram
    private float cutoutAlpha = 0.5f;
    private int atlasTextureId;      // 0 = none set
    private Runnable textureBindHook;

    // ---- GlBridge: buffers ----

    @Override
    public int makeBuffer(int capacityBytes) {
        if (capacityBytes <= 0) {
            throw new IllegalArgumentException("capacityBytes must be positive, got " + capacityBytes);
        }
        int glBufferId = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, glBufferId);
        // Sized once, contents undefined; uploads arrive via writeBuffer.
        // DYNAMIC because arena ranges are rewritten as sections rebake.
        glBufferData(GL_ARRAY_BUFFER, (long) capacityBytes, GL_DYNAMIC_DRAW);

        int vaoId = glGenVertexArrays();
        glBindVertexArray(vaoId);
        glBindBuffer(GL_ARRAY_BUFFER, glBufferId);
        describeVertexLayout();
        // Binding the element buffer while this VAO is bound records it in
        // the VAO. The same GL buffer object is shared by every VAO, so
        // later growth (glBufferData on the same id) is visible to all.
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, sharedIndexBuffer());
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);

        int handle = nextBufferHandle++;
        buffers.put(handle, new BufferState(glBufferId, vaoId, capacityBytes));
        return handle;
    }

    @Override
    public void dropBuffer(int buffer) {
        BufferState state = requireBuffer(buffer);
        buffers.remove(buffer);
        glDeleteVertexArrays(state.vaoId);
        glDeleteBuffers(state.glBufferId);
    }

    @Override
    public void writeBuffer(int buffer, int destinationOffset, ByteBuffer source) {
        BufferState state = requireBuffer(buffer);
        Objects.requireNonNull(source, "source");
        if (destinationOffset < 0 || destinationOffset + source.remaining() > state.capacityBytes) {
            throw new IndexOutOfBoundsException(
                    "write of " + source.remaining() + " bytes at " + destinationOffset
                            + " exceeds buffer capacity " + state.capacityBytes);
        }
        // ARRAY_BUFFER binding is not VAO state, so this is safe whatever
        // VAO is currently bound. LWJGL uploads position..limit; the
        // caller's buffer is not retained and its position is unchanged
        // by glBufferSubData.
        glBindBuffer(GL_ARRAY_BUFFER, state.glBufferId);
        // LWJGL native calls need direct buffers; the GlBridge contract
        // does not promise one, so stage a copy when handed a heap buffer.
        ByteBuffer upload = source;
        if (!upload.isDirect()) {
            upload = BufferUtils.createByteBuffer(source.remaining());
            upload.put(source.duplicate()).flip();
        }
        glBufferSubData(GL_ARRAY_BUFFER, (long) destinationOffset, upload);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    // ---- GlBridge: fences ----

    @Override
    public int issueFence() {
        long sync = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (sync == 0L) {
            throw new IllegalStateException("glFenceSync returned null; GL error " + glGetError());
        }
        int token = nextFenceToken++;
        fences.put(token, sync);
        return token;
    }

    @Override
    public boolean fenceDone(int fenceToken) {
        long sync = requireFence(fenceToken);
        // Timeout 0 and no flush flag: pure poll, never stalls. The fence
        // was issued after the work it guards was submitted, so no flush
        // is needed for it to complete.
        int result = glClientWaitSync(sync, 0, 0L);
        return switch (result) {
            case GL_ALREADY_SIGNALED, GL_CONDITION_SATISFIED -> true;
            case GL_TIMEOUT_EXPIRED -> false;
            default -> throw new IllegalStateException(
                    "glClientWaitSync returned " + result + "; GL error " + glGetError());
        };
    }

    @Override
    public void dropFence(int fenceToken) {
        long sync = requireFence(fenceToken);
        fences.remove(fenceToken);
        glDeleteSync(sync);
    }

    // ---- GlBridge: drawing ----

    @Override
    public void drawQuads(int vertexBuffer, int firstVertex, int quadCount) {
        BufferState state = requireBuffer(vertexBuffer);
        if (firstVertex < 0 || firstVertex % 4 != 0) {
            throw new IllegalArgumentException(
                    "firstVertex must be a non-negative quad boundary, got " + firstVertex);
        }
        if (quadCount <= 0) {
            throw new IllegalArgumentException("quadCount must be positive, got " + quadCount);
        }
        long endBytes = (long) (firstVertex + quadCount * 4) * QuadVertexLayout.STRIDE_BYTES;
        if (endBytes > state.capacityBytes) {
            throw new IndexOutOfBoundsException(
                    "draw of " + quadCount + " quads from vertex " + firstVertex
                            + " ends at byte " + endBytes + ", buffer capacity " + state.capacityBytes);
        }
        glBindVertexArray(state.vaoId);
        ensureIndexCapacity(quadCount);
        glDrawElementsBaseVertex(
                GL_TRIANGLES, quadCount * 6, GL_UNSIGNED_INT, 0L, firstVertex);
        glBindVertexArray(0);
    }

    // ---- terrain shader program ----

    /**
     * Builds the terrain program from the bundled shader resources.
     * Prefer {@link #createTerrainProgram(String, String)} when the host
     * loads shader text through its own resource system (resource packs,
     * reload listeners); this overload reads the classpath directly.
     */
    public void createTerrainProgramFromResources() {
        createTerrainProgram(
                readResource(VERTEX_SHADER_RESOURCE),
                readResource(FRAGMENT_SHADER_RESOURCE));
    }

    /**
     * Compiles and links the terrain program from GLSL source text.
     * Throws with the driver info log on any compile/link failure and
     * leaves no half-built program behind.
     */
    public void createTerrainProgram(String vertexSource, String fragmentSource) {
        Objects.requireNonNull(vertexSource, "vertexSource");
        Objects.requireNonNull(fragmentSource, "fragmentSource");
        if (programId != 0) {
            throw new IllegalStateException("terrain program already created; close() first");
        }
        int vertexShader = compileShader(GL_VERTEX_SHADER, vertexSource, "vexor_terrain.vsh");
        int fragmentShader;
        try {
            fragmentShader = compileShader(GL_FRAGMENT_SHADER, fragmentSource, "vexor_terrain.fsh");
        } catch (RuntimeException failure) {
            glDeleteShader(vertexShader);
            throw failure;
        }
        int program = glCreateProgram();
        glAttachShader(program, vertexShader);
        glAttachShader(program, fragmentShader);
        glLinkProgram(program);
        // Shaders are no longer needed once linked, success or failure.
        glDetachShader(program, vertexShader);
        glDetachShader(program, fragmentShader);
        glDeleteShader(vertexShader);
        glDeleteShader(fragmentShader);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
            String log = glGetProgramInfoLog(program);
            glDeleteProgram(program);
            throw new IllegalStateException("terrain program link failed: " + log);
        }
        programId = program;
        uniformLocations.clear();
    }

    /** Binds the terrain program. Call once before executing draws. */
    public void useTerrainProgram() {
        glUseProgram(requireProgram());
    }

    /** Unbinds any program. Host restores its own state afterwards. */
    public void stopUsingProgram() {
        glUseProgram(0);
    }

    /**
     * Uploads the view-projection matrix (16 floats, column-major, the
     * layout GLSL mat4 uniforms expect with transpose=false). The matrix
     * must already be camera-relative to match the origin uniform: the
     * shader adds origin-minus-camera to local positions, so this matrix
     * is projection * view-with-translation-removed, NOT a full
     * world-space view-projection. Getting this wrong double-applies the
     * camera translation; it is the host integration's responsibility.
     */
    public void setViewProjection(float[] columnMajor16) {
        Objects.requireNonNull(columnMajor16, "columnMajor16");
        if (columnMajor16.length != 16) {
            throw new IllegalArgumentException(
                    "view-projection must have 16 elements, got " + columnMajor16.length);
        }
        glUniformMatrix4fv(uniform("uViewProjection"), false, columnMajor16);
    }

    /**
     * {@link DrawExecutor.OriginSetter} implementation: uploads
     * {@code uSectionOriginMinusCamera} for the next draw. Usable as a
     * method reference: {@code new DrawExecutor(bridge, bridge::setSectionOrigin, ...)}.
     */
    public void setSectionOrigin(SectionTransform transform, float originX, float originY, float originZ) {
        Objects.requireNonNull(transform, "transform");
        glUniform3f(uniform("uSectionOriginMinusCamera"), originX, originY, originZ);
    }

    /** Alpha threshold the cutout pass discards below. Default 0.5. */
    public void setCutoutAlpha(float cutoutAlpha) {
        if (cutoutAlpha <= 0.0f || cutoutAlpha > 1.0f) {
            throw new IllegalArgumentException("cutoutAlpha must be in (0, 1], got " + cutoutAlpha);
        }
        this.cutoutAlpha = cutoutAlpha;
    }

    /**
     * {@link DrawExecutor.PassListener} implementation: pipeline state per
     * surface kind. Opaque/cutout write depth with blending off (cutout
     * adds the alpha threshold); translucent blends back-to-front with
     * depth writes off so blended surfaces do not occlude each other.
     * Depth TEST stays enabled throughout — that, plus framebuffer and
     * viewport, is host frame setup.
     */
    public void applyPassState(SurfaceKind kind) {
        Objects.requireNonNull(kind, "kind");
        switch (kind) {
            case OPAQUE -> {
                glDisable(GL_BLEND);
                glDepthMask(true);
                glUniform1f(uniform("uAlphaCutoff"), 0.0f);
            }
            case CUTOUT -> {
                glDisable(GL_BLEND);
                glDepthMask(true);
                glUniform1f(uniform("uAlphaCutoff"), cutoutAlpha);
            }
            case TRANSLUCENT -> {
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                glDepthMask(false);
                glUniform1f(uniform("uAlphaCutoff"), 0.0f);
            }
        }
    }

    /** Fragment-shader light/fog inputs; call once per frame if used. */
    public void setEnvironment(float skyRed, float skyGreen, float skyBlue,
                               float fogRed, float fogGreen, float fogBlue,
                               float fogStart, float fogEnd) {
        glUniform3f(uniform("uSkyLightColour"), skyRed, skyGreen, skyBlue);
        glUniform3f(uniform("uFogColour"), fogRed, fogGreen, fogBlue);
        glUniform1f(uniform("uFogStart"), fogStart);
        glUniform1f(uniform("uFogEnd"), fogEnd);
    }

    // ---- texture hook ----

    /** GL texture id of the block atlas to bind on unit 0. 0 clears it. */
    public void setAtlasTexture(int glTextureId) {
        this.atlasTextureId = glTextureId;
    }

    /**
     * Custom atlas binding, for hosts where binding the atlas is more
     * than glBindTexture (their own texture manager, mip bias, sampler
     * objects). When set, {@link #bindAtlasTexture()} runs this instead
     * of the plain bind. The hook must leave the atlas on texture unit 0,
     * which is what {@code uAtlas} is pointed at.
     */
    public void setTextureBindHook(Runnable textureBindHook) {
        this.textureBindHook = textureBindHook;
    }

    /** Binds the atlas for terrain draws and points {@code uAtlas} at unit 0. */
    public void bindAtlasTexture() {
        if (textureBindHook != null) {
            textureBindHook.run();
        } else if (atlasTextureId != 0) {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, atlasTextureId);
        } else {
            throw new IllegalStateException(
                    "no atlas texture set and no texture bind hook installed");
        }
        glUniform1i(uniform("uAtlas"), 0);
    }

    // ---- lifecycle ----

    /**
     * Deletes every GL object this bridge owns. Render thread, context
     * current. The bridge must not be used afterwards. Does not restore
     * host GL state; see class contract.
     */
    @Override
    public void close() {
        for (BufferState state : buffers.values()) {
            glDeleteVertexArrays(state.vaoId);
            glDeleteBuffers(state.glBufferId);
        }
        buffers.clear();
        for (long sync : fences.values()) {
            glDeleteSync(sync);
        }
        fences.clear();
        if (indexBufferId != 0) {
            glDeleteBuffers(indexBufferId);
            indexBufferId = 0;
            indexCapacityQuads = 0;
        }
        if (programId != 0) {
            glDeleteProgram(programId);
            programId = 0;
            uniformLocations.clear();
        }
    }

    // ---- internals ----

    /**
     * Attribute pointers for QuadVertexLayout. Must be called with the
     * VAO and the vertex buffer bound. Integer attributes (position,
     * flags, light, material) use glVertexAttribIPointer so values reach
     * the shader unconverted, matching its ivec3/uint/uvec2 inputs;
     * colour and normal are normalised fixed-point read as floats.
     * Locations match the layout(location = N) qualifiers in
     * vexor_terrain.vsh.
     */
    private void describeVertexLayout() {
        int stride = QuadVertexLayout.STRIDE_BYTES;
        glEnableVertexAttribArray(0);
        glVertexAttribIPointer(0, 3, GL_SHORT, stride, QuadVertexLayout.OFFSET_POSITION);
        glEnableVertexAttribArray(1);
        glVertexAttribIPointer(1, 1, GL_UNSIGNED_SHORT, stride, QuadVertexLayout.OFFSET_FLAGS);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 2, GL_FLOAT, false, stride, QuadVertexLayout.OFFSET_UV);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 4, GL_UNSIGNED_BYTE, true, stride, QuadVertexLayout.OFFSET_COLOUR);
        glEnableVertexAttribArray(4);
        glVertexAttribIPointer(4, 2, GL_UNSIGNED_SHORT, stride, QuadVertexLayout.OFFSET_LIGHT);
        glEnableVertexAttribArray(5);
        glVertexAttribPointer(5, 3, GL_BYTE, true, stride, QuadVertexLayout.OFFSET_NORMAL);
        glEnableVertexAttribArray(6);
        glVertexAttribIPointer(6, 1, GL_UNSIGNED_BYTE, stride, QuadVertexLayout.OFFSET_MATERIAL);
    }

    private int sharedIndexBuffer() {
        if (indexBufferId == 0) {
            indexBufferId = glGenBuffers();
        }
        return indexBufferId;
    }

    /**
     * Grows the shared index buffer until it can address
     * {@code quadCount} quads. Called with the draw's VAO bound, so the
     * element-buffer binding lands in that VAO; the buffer object itself
     * is shared, so every other VAO sees the new contents through the
     * same id. Growth doubles to amortise reallocations; old contents are
     * discarded (glBufferData) because the pattern is regenerated whole.
     */
    private void ensureIndexCapacity(int quadCount) {
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, sharedIndexBuffer());
        if (quadCount <= indexCapacityQuads) {
            return;
        }
        int newCapacity = Math.max(INITIAL_INDEX_QUADS, indexCapacityQuads);
        while (newCapacity < quadCount) {
            newCapacity *= 2;
        }
        IntBuffer indices = BufferUtils.createIntBuffer(newCapacity * 6);
        for (int quad = 0; quad < newCapacity; quad++) {
            int base = quad * 4;
            indices.put(base).put(base + 1).put(base + 2);
            indices.put(base).put(base + 2).put(base + 3);
        }
        indices.flip();
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        indexCapacityQuads = newCapacity;
    }

    private int compileShader(int type, String source, String label) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(label + " compile failed: " + log);
        }
        return shader;
    }

    private int uniform(String name) {
        requireProgram();
        Integer location = uniformLocations.get(name);
        if (location == null) {
            location = glGetUniformLocation(programId, name);
            if (location < 0) {
                // A missing uniform means shader and bridge disagree;
                // failing loudly beats silently drawing wrong.
                throw new IllegalStateException(
                        "uniform " + name + " not found in terrain program");
            }
            uniformLocations.put(name, location);
        }
        return location;
    }

    private int requireProgram() {
        if (programId == 0) {
            throw new IllegalStateException(
                    "terrain program not created yet; call createTerrainProgram first");
        }
        return programId;
    }

    private BufferState requireBuffer(int buffer) {
        BufferState state = buffers.get(buffer);
        if (state == null) {
            throw new IllegalArgumentException("unknown buffer handle " + buffer);
        }
        return state;
    }

    private long requireFence(int fenceToken) {
        Long sync = fences.get(fenceToken);
        if (sync == null) {
            throw new IllegalArgumentException("unknown fence token " + fenceToken);
        }
        return sync;
    }

    private static String readResource(String path) {
        try (InputStream in = LwjglGlBridge.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("shader resource not on classpath: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not read shader resource " + path, e);
        }
    }
}
