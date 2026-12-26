package com.arzh.vexor.client.render.host.gl.lwjgl;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.BufferLedger;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.GlDrawException;
import com.arzh.vexor.client.render.draw.QuadIndexPattern;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.draw.TerrainGlPort;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * LWJGL implementation of {@link GlBridge} (buffers/fences/uploads) and
 * {@link TerrainGlPort} (frame/pass/section drawing) for VEXOR's 32-byte
 * terrain vertex format. This is the only class in the tree that imports
 * LWJGL; everything above it is pure and unit-tested with fakes.
 *
 * <p>Design: docs/design/gl-bridge.md. Summary of the contract:
 * <ul>
 *   <li>One terrain vertex buffer (arena backing store) plus one shared
 *       quad index buffer; standalone buffers via {@link #makeBuffer}.</li>
 *   <li>Partial uploads use {@code glBufferSubData}; whole-buffer rewrites
 *       and respecs orphan first ({@code glBufferData} with null data) so
 *       the driver can supply fresh storage instead of stalling.</li>
 *   <li>Per-section origin uniform set once per section draw; vertices in
 *       the buffer stay model-local.</li>
 *   <li>{@code glGetError} checked at defined points (initialise, shader
 *       compile/link, buffer create/respec, pass end, frame end), not per
 *       section. Failures throw {@link GlDrawException}; the draw loop
 *       trips its gate and falls back to vanilla.</li>
 *   <li>{@link #close()} is idempotent and releases everything; dimension
 *       change is close + initialise again.</li>
 * </ul>
 *
 * <p>All methods assume the render thread with a current GL context and
 * LWJGL capabilities already created by the host (Minecraft). Not
 * synchronised. Runtime status: NOT_RUN — compile-checked against LWJGL
 * 3.3.3, never booted in Minecraft or a GL context in this environment.
 */
public final class LwjglTerrainBridge implements GlBridge, TerrainGlPort, AutoCloseable {

    private static final String VERTEX_SHADER_RESOURCE =
            "/assets/vexor/shaders/core/vexor_terrain.vsh";
    private static final String FRAGMENT_SHADER_RESOURCE =
            "/assets/vexor/shaders/core/vexor_terrain.fsh";

    // Attribute locations, matching vexor_terrain.vsh layout qualifiers.
    private static final int LOC_POSITION = 0;
    private static final int LOC_FLAGS = 1;
    private static final int LOC_UV = 2;
    private static final int LOC_COLOUR = 3;
    private static final int LOC_LIGHT = 4;
    private static final int LOC_NORMAL = 5;
    private static final int LOC_MATERIAL = 6;

    private final String vertexShaderSource;
    private final String fragmentShaderSource;
    private final BufferLedger ledger = new BufferLedger();

    /** Standalone buffers by VEXOR handle: handle -> {glId, capacityBytes}. */
    private final Map<Integer, int[]> standaloneBuffers = new HashMap<>();
    /** Fence tokens by VEXOR token: token -> GL sync object address. */
    private final Map<Integer, Long> fences = new HashMap<>();
    private int nextHandle = 1;
    private int nextFenceToken = 1;

    private boolean initialised;
    private int program;
    private int vertexArray;
    private int terrainBuffer;
    private int terrainBufferHandle;
    private int indexBuffer;

    private int uniformOrigin;
    private int uniformViewProjection;
    private int uniformAtlas;
    private int uniformAlphaCutoff;
    private int uniformSkyLightColour;
    private int uniformFogColour;
    private int uniformFogStart;
    private int uniformFogEnd;

    // Caller GL state saved by beginFrame, restored by endFrame.
    private int savedProgram;
    private int savedVertexArray;
    private int savedTexture;
    private int savedActiveTexture;
    private boolean savedBlend;
    private boolean savedDepthTest;
    private boolean savedDepthMask;
    private boolean frameOpen;

    public LwjglTerrainBridge(String vertexShaderSource, String fragmentShaderSource) {
        this.vertexShaderSource = Objects.requireNonNull(vertexShaderSource, "vertexShaderSource");
        this.fragmentShaderSource =
                Objects.requireNonNull(fragmentShaderSource, "fragmentShaderSource");
    }

    /**
     * Bridge using the shader sources packaged as classpath resources.
     *
     * @throws GlDrawException if the resources are missing (fail-open: the
     *                         caller disables VEXOR drawing)
     */
    public static LwjglTerrainBridge createDefault() {
        return new LwjglTerrainBridge(
                readResource(VERTEX_SHADER_RESOURCE),
                readResource(FRAGMENT_SHADER_RESOURCE));
    }

    private static String readResource(String path) {
        try (InputStream in = LwjglTerrainBridge.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new GlDrawException("shader resource missing: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new GlDrawException("could not read shader resource " + path, e);
        }
    }

    public BufferLedger ledger() {
        return ledger;
    }

    public boolean isInitialised() {
        return initialised;
    }

    /**
     * Creates program, VAO, terrain vertex buffer and index buffer.
     * Idempotent while initialised. On any failure everything created so
     * far is deleted and {@link GlDrawException} propagates (fail-open).
     *
     * @param terrainCapacityBytes arena backing-store size; must hold at
     *                             least one quad and be quad-aligned
     */
    public void initialise(int terrainCapacityBytes) {
        if (initialised) {
            return;
        }
        if (terrainCapacityBytes < QuadVertexLayout.QUAD_BYTES
                || terrainCapacityBytes % QuadVertexLayout.QUAD_BYTES != 0) {
            throw new IllegalArgumentException(
                    "terrain capacity must be quad-aligned, got " + terrainCapacityBytes);
        }
        try {
            program = buildProgram();
            resolveUniforms();
            vertexArray = GL30.glGenVertexArrays();
            terrainBuffer = GL15.glGenBuffers();
            indexBuffer = GL15.glGenBuffers();
            if (vertexArray == 0 || terrainBuffer == 0 || indexBuffer == 0) {
                throw new GlDrawException("GL object creation returned 0");
            }

            GL30.glBindVertexArray(vertexArray);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, terrainBuffer);
            // Orphan-style allocation: null data, contents undefined until
            // section uploads land. DYNAMIC because sections bake/unbake
            // while the buffer is drawn every frame.
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, terrainCapacityBytes, GL15.GL_DYNAMIC_DRAW);
            bindVertexAttributes();

            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
            uploadIndexPattern(BufferLedger.INITIAL_INDEX_QUADS);
            GL30.glBindVertexArray(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
            checkError("initialise");

            terrainBufferHandle = nextHandle++;
            standaloneBuffers.put(terrainBufferHandle,
                    new int[]{terrainBuffer, terrainCapacityBytes});
            ledger.recordVertexCapacity(terrainCapacityBytes);
            initialised = true;
        } catch (RuntimeException failure) {
            close();
            if (failure instanceof GlDrawException glFailure) {
                throw glFailure;
            }
            throw new GlDrawException("initialise failed: " + failure.getMessage(), failure);
        }
    }

    /** Handle of the terrain arena buffer, for UploadRing destinations. */
    public int terrainBufferHandle() {
        requireInitialised();
        return terrainBufferHandle;
    }

    /**
     * Deletes every GL object this bridge owns. Idempotent; safe after a
     * failed initialise and safe to call twice. Dimension change and
     * shutdown both come through here.
     */
    @Override
    public void close() {
        for (long sync : fences.values()) {
            GL32.glDeleteSync(sync);
        }
        fences.clear();
        for (int[] buffer : standaloneBuffers.values()) {
            if (buffer[0] != terrainBuffer) {
                GL15.glDeleteBuffers(buffer[0]);
            }
        }
        standaloneBuffers.clear();
        if (indexBuffer != 0) {
            GL15.glDeleteBuffers(indexBuffer);
            indexBuffer = 0;
        }
        if (terrainBuffer != 0) {
            GL15.glDeleteBuffers(terrainBuffer);
            terrainBuffer = 0;
        }
        if (vertexArray != 0) {
            GL30.glDeleteVertexArrays(vertexArray);
            vertexArray = 0;
        }
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }
        terrainBufferHandle = 0;
        frameOpen = false;
        initialised = false;
        ledger.recordVertexCapacity(0);
        ledger.recordIndexCapacity(0);
    }

    // ---- GlBridge: buffers, uploads, fences ----

    @Override
    public int makeBuffer(int capacityBytes) {
        requireInitialised();
        if (capacityBytes <= 0) {
            throw new IllegalArgumentException("capacityBytes must be positive");
        }
        int glId = GL15.glGenBuffers();
        if (glId == 0) {
            throw new GlDrawException("glGenBuffers returned 0");
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, glId);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, capacityBytes, GL15.GL_DYNAMIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        checkError("makeBuffer");
        int handle = nextHandle++;
        standaloneBuffers.put(handle, new int[]{glId, capacityBytes});
        return handle;
    }

    @Override
    public void dropBuffer(int buffer) {
        int[] entry = standaloneBuffers.remove(buffer);
        if (entry == null) {
            return;
        }
        if (entry[0] == terrainBuffer) {
            // The terrain buffer's lifetime is close()'s, not a handle drop.
            standaloneBuffers.put(buffer, entry);
            throw new GlDrawException("terrain buffer cannot be dropped by handle; use close()");
        }
        GL15.glDeleteBuffers(entry[0]);
    }

    /**
     * Re-specifies a buffer at a new capacity, orphaning its old storage.
     * Contents are undefined afterwards; caller re-uploads what it needs.
     */
    public void respecBuffer(int buffer, int newCapacityBytes) {
        int[] entry = requireBuffer(buffer);
        if (newCapacityBytes <= 0) {
            throw new IllegalArgumentException("newCapacityBytes must be positive");
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, entry[0]);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, newCapacityBytes, GL15.GL_DYNAMIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        checkError("respecBuffer");
        entry[1] = newCapacityBytes;
        ledger.recordOrphan();
        if (entry[0] == terrainBuffer) {
            ledger.recordVertexCapacity(newCapacityBytes);
        }
    }

    @Override
    public void writeBuffer(int buffer, int destinationOffset, ByteBuffer source) {
        int[] entry = requireBuffer(buffer);
        Objects.requireNonNull(source, "source");
        int byteCount = source.remaining();
        if (destinationOffset < 0 || destinationOffset + byteCount > entry[1]) {
            throw new GlDrawException(
                    "write of " + byteCount + " bytes at " + destinationOffset
                            + " exceeds buffer capacity " + entry[1]);
        }
        boolean orphan = ledger.shouldOrphanBeforeWrite(entry[1], byteCount)
                && destinationOffset == 0;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, entry[0]);
        if (orphan) {
            // Whole-buffer rewrite: hand the old storage back so the driver
            // need not stall on in-flight reads of it.
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, entry[1], GL15.GL_DYNAMIC_DRAW);
        }
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, destinationOffset, source);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        checkError("writeBuffer");
        ledger.recordUpload(byteCount, orphan);
    }

    @Override
    public int issueFence() {
        requireInitialised();
        long sync = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (sync == 0L) {
            throw new GlDrawException("glFenceSync returned null");
        }
        int token = nextFenceToken++;
        fences.put(token, sync);
        return token;
    }

    @Override
    public boolean fenceDone(int fenceToken) {
        Long sync = fences.get(fenceToken);
        if (sync == null) {
            return true; // Unknown/dropped token: nothing to wait for.
        }
        int status = GL32.glClientWaitSync(sync, 0, 0L);
        if (status == GL32.GL_WAIT_FAILED) {
            throw new GlDrawException("glClientWaitSync failed");
        }
        return status == GL32.GL_ALREADY_SIGNALED
                || status == GL32.GL_CONDITION_SATISFIED;
    }

    @Override
    public void dropFence(int fenceToken) {
        Long sync = fences.remove(fenceToken);
        if (sync != null) {
            GL32.glDeleteSync(sync);
        }
    }

    /**
     * Indexed draw from the terrain buffer using the shared quad pattern.
     * Assumes {@link #beginFrame} has bound program/VAO; grows the index
     * buffer first if this draw exceeds its quad capacity.
     */
    @Override
    public void drawQuads(int vertexBuffer, int firstVertex, int quadCount) {
        requireInitialised();
        int[] entry = requireBuffer(vertexBuffer);
        if (entry[0] != terrainBuffer) {
            throw new GlDrawException(
                    "drawQuads only draws from the terrain buffer (VAO attributes point there)");
        }
        if (firstVertex < 0 || quadCount <= 0) {
            throw new IllegalArgumentException(
                    "firstVertex/quadCount invalid: " + firstVertex + "/" + quadCount);
        }
        ensureIndexCapacity(quadCount);
        GL32.glDrawElementsBaseVertex(
                GL11.GL_TRIANGLES,
                quadCount * BufferLedger.INDICES_PER_QUAD,
                GL11.GL_UNSIGNED_INT,
                0L,
                firstVertex);
        ledger.recordDraw(quadCount);
    }

    // ---- TerrainGlPort: frame / pass / section ----

    @Override
    public void beginFrame(FrameState frame) {
        requireInitialised();
        if (frameOpen) {
            throw new GlDrawException("beginFrame called while a frame is already open");
        }
        savedProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        savedVertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        savedActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        savedTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        savedBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        savedDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        savedDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        GL20.glUseProgram(program);
        GL30.glBindVertexArray(vertexArray);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, frame.atlasTexture());
        GL20.glUniform1i(uniformAtlas, 0);
        // VP convention: projection x view WITHOUT camera translation.
        // Section origins arrive camera-relative (drawSection), so a
        // translated view matrix here would double-translate the world.
        GL20.glUniformMatrix4fv(uniformViewProjection, false, floatBuffer(frame.viewProjection()));
        GL20.glUniform3fv(uniformSkyLightColour, floatBuffer(frame.skyLightColour()));
        GL20.glUniform3fv(uniformFogColour, floatBuffer(frame.fogColour()));
        GL20.glUniform1f(uniformFogStart, frame.fogStart());
        GL20.glUniform1f(uniformFogEnd, frame.fogEnd());
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        try {
            checkError("beginFrame");
        } catch (RuntimeException failure) {
            // Do not leak our bindings into the caller's frame.
            frameOpen = true;
            try { endFrame(); } catch (RuntimeException ignored) { }
            throw failure;
        }
        frameOpen = true;
    }

    @Override
    public void beginPass(SurfaceKind kind, FrameState frame) {
        requireInitialised();
        switch (kind) {
            case OPAQUE -> {
                GL11.glDisable(GL11.GL_BLEND);
                GL11.glDepthMask(true);
                GL20.glUniform1f(uniformAlphaCutoff, 0.0f);
            }
            case CUTOUT -> {
                GL11.glDisable(GL11.GL_BLEND);
                GL11.glDepthMask(true);
                GL20.glUniform1f(uniformAlphaCutoff, frame.alphaCutoff());
            }
            case TRANSLUCENT -> {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDepthMask(false);
                GL20.glUniform1f(uniformAlphaCutoff, 0.0f);
            }
        }
        checkError("beginPass " + kind);
    }

    @Override
    public void drawSection(DrawBatch.DrawEntry entry, float[] originMinusCamera) {
        requireInitialised();
        Objects.requireNonNull(entry, "entry");
        if (originMinusCamera == null || originMinusCamera.length != 3) {
            throw new IllegalArgumentException("originMinusCamera must be an xyz triple");
        }
        // The origin uniform is set exactly once for this section; buffer
        // vertices stay model-local.
        GL20.glUniform3f(uniformOrigin,
                originMinusCamera[0], originMinusCamera[1], originMinusCamera[2]);
        drawQuads(terrainBufferHandle, entry.firstVertex(), entry.quadCount());
    }

    @Override
    public void endFrame() {
        if (!frameOpen) {
            return;
        }
        frameOpen = false;
        try {
            checkError("frame draws");
        } finally {
        GL20.glUseProgram(savedProgram);
        GL30.glBindVertexArray(savedVertexArray);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, savedTexture);
        if (savedBlend) {
            GL11.glEnable(GL11.GL_BLEND);
        } else {
            GL11.glDisable(GL11.GL_BLEND);
        }
        if (savedDepthTest) {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        } else {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        GL11.glDepthMask(savedDepthMask);
        GL13.glActiveTexture(savedActiveTexture);
        }
    }

    // ---- internals ----

    private void bindVertexAttributes() {
        int stride = QuadVertexLayout.STRIDE_BYTES;
        // Integer attributes must use the IPointer form: the shader declares
        // ivec3/uint/uvec2 inputs and does its own scaling.
        GL30.glVertexAttribIPointer(LOC_POSITION, 3, GL11.GL_SHORT, stride,
                QuadVertexLayout.OFFSET_POSITION);
        GL30.glVertexAttribIPointer(LOC_FLAGS, 1, GL11.GL_UNSIGNED_SHORT, stride,
                QuadVertexLayout.OFFSET_FLAGS);
        GL20.glVertexAttribPointer(LOC_UV, 2, GL11.GL_FLOAT, false, stride,
                QuadVertexLayout.OFFSET_UV);
        GL20.glVertexAttribPointer(LOC_COLOUR, 4, GL11.GL_UNSIGNED_BYTE, true, stride,
                QuadVertexLayout.OFFSET_COLOUR);
        GL30.glVertexAttribIPointer(LOC_LIGHT, 2, GL11.GL_UNSIGNED_SHORT, stride,
                QuadVertexLayout.OFFSET_LIGHT);
        // Normalised i8: GL maps -128..127 to -1..1 while the encoder clamps
        // to +/-127, so GPU normals are 127/128 of CPU-decoded magnitude.
        // Documented in the design note; invisible for directional shading.
        GL20.glVertexAttribPointer(LOC_NORMAL, 3, GL11.GL_BYTE, true, stride,
                QuadVertexLayout.OFFSET_NORMAL);
        GL30.glVertexAttribIPointer(LOC_MATERIAL, 1, GL11.GL_UNSIGNED_BYTE, stride,
                QuadVertexLayout.OFFSET_MATERIAL);
        for (int location = 0; location <= LOC_MATERIAL; location++) {
            GL20.glEnableVertexAttribArray(location);
        }
    }

    private void ensureIndexCapacity(int quadCount) {
        if (!ledger.indexGrowthNeeded(quadCount)) {
            return;
        }
        int newCapacity = ledger.indexCapacityFor(quadCount);
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
        uploadIndexPattern(newCapacity); // re-specifies: orphan + refill
        checkError("index buffer growth");
        ledger.recordOrphan();
    }

    /** Caller must have the EBO bound (or the VAO that owns it). */
    private void uploadIndexPattern(int quadCapacity) {
        ByteBuffer indices = QuadIndexPattern.buildIndexBytes(quadCapacity);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_DYNAMIC_DRAW);
        ledger.recordIndexCapacity(quadCapacity);
        ledger.recordUpload(indices.capacity(), false);
    }

    private int buildProgram() {
        int vertexShader = compileShader(GL20.GL_VERTEX_SHADER, vertexShaderSource, "vertex");
        int fragmentShader;
        try {
            fragmentShader = compileShader(
                    GL20.GL_FRAGMENT_SHADER, fragmentShaderSource, "fragment");
        } catch (RuntimeException failure) {
            GL20.glDeleteShader(vertexShader);
            throw failure;
        }
        int linkedProgram = GL20.glCreateProgram();
        if (linkedProgram == 0) {
            GL20.glDeleteShader(vertexShader);
            GL20.glDeleteShader(fragmentShader);
            throw new GlDrawException("glCreateProgram returned 0");
        }
        GL20.glAttachShader(linkedProgram, vertexShader);
        GL20.glAttachShader(linkedProgram, fragmentShader);
        GL20.glLinkProgram(linkedProgram);
        // Shaders are no longer needed once linked, success or failure.
        GL20.glDeleteShader(vertexShader);
        GL20.glDeleteShader(fragmentShader);
        if (GL20.glGetProgrami(linkedProgram, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(linkedProgram);
            GL20.glDeleteProgram(linkedProgram);
            throw new GlDrawException("terrain shader link failed: " + log);
        }
        checkError("shader link");
        return linkedProgram;
    }

    private int compileShader(int type, String source, String stageName) {
        int shader = GL20.glCreateShader(type);
        if (shader == 0) {
            throw new GlDrawException("glCreateShader returned 0 for " + stageName);
        }
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new GlDrawException(
                    "terrain " + stageName + " shader compile failed: " + log);
        }
        return shader;
    }

    private void resolveUniforms() {
        uniformOrigin = requireUniform("uSectionOriginMinusCamera");
        uniformViewProjection = requireUniform("uViewProjection");
        uniformAtlas = requireUniform("uAtlas");
        uniformAlphaCutoff = requireUniform("uAlphaCutoff");
        uniformSkyLightColour = requireUniform("uSkyLightColour");
        uniformFogColour = requireUniform("uFogColour");
        uniformFogStart = requireUniform("uFogStart");
        uniformFogEnd = requireUniform("uFogEnd");
    }

    private int requireUniform(String name) {
        int location = GL20.glGetUniformLocation(program, name);
        if (location < 0) {
            throw new GlDrawException(
                    "terrain shader is missing required uniform " + name
                            + " (renamed or optimised out?)");
        }
        return location;
    }

    private void requireInitialised() {
        if (!initialised) {
            throw new GlDrawException("bridge not initialised (or already closed)");
        }
    }

    private int[] requireBuffer(int handle) {
        requireInitialised();
        int[] entry = standaloneBuffers.get(handle);
        if (entry == null) {
            throw new GlDrawException("unknown buffer handle " + handle);
        }
        return entry;
    }

    private static void checkError(String where) {
        int error = GL11.glGetError();
        if (error != GL11.GL_NO_ERROR) {
            throw new GlDrawException(
                    "GL error 0x" + Integer.toHexString(error) + " at " + where);
        }
    }

    private static FloatBuffer floatBuffer(float[] values) {
        FloatBuffer buffer = ByteBuffer
                .allocateDirect(values.length * Float.BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
        buffer.put(values).flip();
        return buffer;
    }
}
