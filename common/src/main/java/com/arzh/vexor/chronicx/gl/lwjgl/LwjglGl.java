package com.arzh.vexor.chronicx.gl.lwjgl;

import com.arzh.vexor.chronicx.gl.Gl;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * The real driver path: {@link Gl} implemented over LWJGL 3, the binding
 * Minecraft/NeoForge already ships. Deliberately mechanical — every method
 * is one LWJGL call with no decisions, so all behaviour worth testing lives
 * in the dependency-free classes above this layer and is covered against a
 * recording fake. What this class adds is only "does it compile against
 * LWJGL and name the right entry points"; whether a driver accepts the
 * shaders and draws correctly needs a live GL context (Ajay's machine /
 * in-game boot test) and is NOT claimed from compilation alone.
 *
 * <p>Requires a current GL 3.3+ core context on the calling thread
 * (base-vertex and instanced draws are 3.2/3.1; VAOs are 3.0).
 */
public final class LwjglGl implements Gl {

    @Override public int genBuffer() { return GL15.glGenBuffers(); }
    @Override public void bindBuffer(int target, int buffer) { GL15.glBindBuffer(target, buffer); }
    @Override public void bufferData(int target, long sizeBytes, int usage) {
        GL15.glBufferData(target, sizeBytes, usage);
    }
    @Override public void bufferSubData(int target, long offsetBytes, ByteBuffer data) {
        GL15.glBufferSubData(target, offsetBytes, data);
    }
    @Override public void deleteBuffer(int buffer) { GL15.glDeleteBuffers(buffer); }

    @Override public int genVertexArray() { return GL30.glGenVertexArrays(); }
    @Override public void bindVertexArray(int vao) { GL30.glBindVertexArray(vao); }
    @Override public void deleteVertexArray(int vao) { GL30.glDeleteVertexArrays(vao); }
    @Override public void vertexAttribPointer(int location, int components, int type,
                                              boolean normalized, int strideBytes, long offsetBytes) {
        GL20.glVertexAttribPointer(location, components, type, normalized, strideBytes, offsetBytes);
    }
    @Override public void enableVertexAttribArray(int location) { GL20.glEnableVertexAttribArray(location); }
    @Override public void disableVertexAttribArray(int location) { GL20.glDisableVertexAttribArray(location); }

    @Override public int createShader(int stage) { return GL20.glCreateShader(stage); }
    @Override public void shaderSource(int shader, String source) { GL20.glShaderSource(shader, source); }
    @Override public void compileShader(int shader) { GL20.glCompileShader(shader); }
    @Override public int getShaderInt(int shader, int pname) { return GL20.glGetShaderi(shader, pname); }
    @Override public String getShaderInfoLog(int shader) { return GL20.glGetShaderInfoLog(shader); }
    @Override public void deleteShader(int shader) { GL20.glDeleteShader(shader); }
    @Override public int createProgram() { return GL20.glCreateProgram(); }
    @Override public void attachShader(int program, int shader) { GL20.glAttachShader(program, shader); }
    @Override public void linkProgram(int program) { GL20.glLinkProgram(program); }
    @Override public int getProgramInt(int program, int pname) { return GL20.glGetProgrami(program, pname); }
    @Override public String getProgramInfoLog(int program) { return GL20.glGetProgramInfoLog(program); }
    @Override public void deleteProgram(int program) { GL20.glDeleteProgram(program); }
    @Override public void useProgram(int program) { GL20.glUseProgram(program); }
    @Override public int getUniformLocation(int program, String name) {
        return GL20.glGetUniformLocation(program, name);
    }
    @Override public void uniform1i(int location, int value) { GL20.glUniform1i(location, value); }
    @Override public void uniform1f(int location, float value) { GL20.glUniform1f(location, value); }
    @Override public void uniform3f(int location, float x, float y, float z) {
        GL20.glUniform3f(location, x, y, z);
    }
    @Override public void uniformMatrix4fv(int location, FloatBuffer columnMajor16) {
        GL20.glUniformMatrix4fv(location, false, columnMajor16);
    }

    @Override public void activeTexture(int unit) { GL13.glActiveTexture(unit); }
    @Override public void bindTexture(int target, int texture) { GL11.glBindTexture(target, texture); }

    @Override public void enable(int cap) { GL11.glEnable(cap); }
    @Override public void disable(int cap) { GL11.glDisable(cap); }
    @Override public void blendFunc(int src, int dst) { GL11.glBlendFunc(src, dst); }
    @Override public void depthFunc(int func) { GL11.glDepthFunc(func); }
    @Override public void depthMask(boolean write) { GL11.glDepthMask(write); }
    @Override public void cullFace(int face) { GL11.glCullFace(face); }

    @Override public void drawArrays(int mode, int firstVertex, int vertexCount) {
        GL11.glDrawArrays(mode, firstVertex, vertexCount);
    }
    @Override public void drawArraysInstanced(int mode, int firstVertex, int vertexCount, int instances) {
        GL31.glDrawArraysInstanced(mode, firstVertex, vertexCount, instances);
    }
    @Override public void drawElements(int mode, int indexCount, int indexType, long indexByteOffset) {
        GL11.glDrawElements(mode, indexCount, indexType, indexByteOffset);
    }
    @Override public void drawElementsBaseVertex(int mode, int indexCount, int indexType,
                                                 long indexByteOffset, int baseVertex) {
        GL32.glDrawElementsBaseVertex(mode, indexCount, indexType, indexByteOffset, baseVertex);
    }
    @Override public void drawElementsInstancedBaseVertex(int mode, int indexCount, int indexType,
                                                          long indexByteOffset, int instances, int baseVertex) {
        GL32.glDrawElementsInstancedBaseVertex(mode, indexCount, indexType, indexByteOffset, instances, baseVertex);
    }

    @Override public int getError() { return GL11.glGetError(); }
}
