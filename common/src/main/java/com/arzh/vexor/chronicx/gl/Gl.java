package com.arzh.vexor.chronicx.gl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * The narrow slice of OpenGL 3.3 core that ChronicX actually calls.
 *
 * <p>Clean-room design (Phase 2, lane C): written from the public OpenGL
 * specification and general knowledge only. No Sodium, Vexor or Majium
 * implementation was opened or read. Constant values are the fixed numeric
 * values assigned by the OpenGL specification itself.
 *
 * <p>Why an interface at all: the draw logic (range checks, state diffing,
 * shader lifetime, which draw entry point a batch needs) is testable on a
 * CPU-only machine against a recording fake, while the one class that
 * touches a real driver ({@code lwjgl.LwjglGl}) stays a thin, mechanical
 * translation layer with no decisions in it. In the game, LWJGL is the
 * binding Minecraft already ships, so the adapter is what runs there.
 *
 * <p>All methods must be called on the thread that owns the GL context.
 * Implementations do not synchronize.
 */
public interface Gl {

    // Primitive modes (GL spec values)
    int POINTS = 0x0000, LINES = 0x0001, LINE_STRIP = 0x0003;
    int TRIANGLES = 0x0004, TRIANGLE_STRIP = 0x0005, TRIANGLE_FAN = 0x0006;

    // Buffer targets / usage
    int ARRAY_BUFFER = 0x8892, ELEMENT_ARRAY_BUFFER = 0x8893;
    int STREAM_DRAW = 0x88E0, STATIC_DRAW = 0x88E4, DYNAMIC_DRAW = 0x88E8;

    // Attribute / index element types
    int UNSIGNED_BYTE = 0x1401, UNSIGNED_SHORT = 0x1403, UNSIGNED_INT = 0x1405;
    int FLOAT = 0x1406;

    // Shaders
    int VERTEX_SHADER = 0x8B31, FRAGMENT_SHADER = 0x8B30;
    int COMPILE_STATUS = 0x8B81, LINK_STATUS = 0x8B82;

    // Fixed-function state this renderer toggles
    int DEPTH_TEST = 0x0B71, BLEND = 0x0BE2, CULL_FACE = 0x0B44;
    int LESS = 0x0201, LEQUAL = 0x0203, ALWAYS = 0x0207;
    int SRC_ALPHA = 0x0302, ONE_MINUS_SRC_ALPHA = 0x0303, ONE = 1, ZERO = 0;
    int BACK = 0x0405, FRONT = 0x0404;

    // Textures
    int TEXTURE_2D = 0x0DE1, TEXTURE0 = 0x84C0;

    int NO_ERROR = 0;

    // --- buffers ---
    int genBuffer();
    void bindBuffer(int target, int buffer);
    void bufferData(int target, long sizeBytes, int usage);
    void bufferSubData(int target, long offsetBytes, ByteBuffer data);
    void deleteBuffer(int buffer);

    // --- vertex arrays ---
    int genVertexArray();
    void bindVertexArray(int vao);
    void deleteVertexArray(int vao);
    void vertexAttribPointer(int location, int components, int type,
                             boolean normalized, int strideBytes, long offsetBytes);
    void enableVertexAttribArray(int location);
    void disableVertexAttribArray(int location);

    // --- shaders / programs ---
    int createShader(int stage);
    void shaderSource(int shader, String source);
    void compileShader(int shader);
    int getShaderInt(int shader, int pname);
    String getShaderInfoLog(int shader);
    void deleteShader(int shader);
    int createProgram();
    void attachShader(int program, int shader);
    void linkProgram(int program);
    int getProgramInt(int program, int pname);
    String getProgramInfoLog(int program);
    void deleteProgram(int program);
    void useProgram(int program);
    int getUniformLocation(int program, String name);
    void uniform1i(int location, int value);
    void uniform1f(int location, float value);
    void uniform3f(int location, float x, float y, float z);
    void uniformMatrix4fv(int location, FloatBuffer columnMajor16);

    // --- textures ---
    void activeTexture(int unit); // TEXTURE0 + n
    void bindTexture(int target, int texture);

    // --- state ---
    void enable(int cap);
    void disable(int cap);
    void blendFunc(int src, int dst);
    void depthFunc(int func);
    void depthMask(boolean write);
    void cullFace(int face);

    // --- draws. indexByteOffset is a byte offset into the bound index buffer. ---
    void drawArrays(int mode, int firstVertex, int vertexCount);
    void drawArraysInstanced(int mode, int firstVertex, int vertexCount, int instances);
    void drawElements(int mode, int indexCount, int indexType, long indexByteOffset);
    void drawElementsBaseVertex(int mode, int indexCount, int indexType,
                                long indexByteOffset, int baseVertex);
    void drawElementsInstancedBaseVertex(int mode, int indexCount, int indexType,
                                         long indexByteOffset, int instances, int baseVertex);

    int getError();
}
