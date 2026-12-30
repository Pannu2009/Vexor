package com.arzh.vexor.chronicx.sink.lwjgl;
import com.arzh.vexor.chronicx.gl.Gl;
import com.arzh.vexor.chronicx.gl.lwjgl.LwjglGl;
import com.arzh.vexor.chronicx.sink.GlStateQuery;
import org.lwjgl.opengl.GL11;
import java.nio.ByteBuffer; import java.nio.FloatBuffer;
/** Phase 2 LWJGL adapter (delegated, it is final) plus state readback,
 *  so the sink can snapshot/restore caller GL state. Mechanical. */
public final class LwjglGlWithStateQuery implements Gl, GlStateQuery {
    private final LwjglGl delegate = new LwjglGl();
    @Override public int getInteger(int pname) { return GL11.glGetInteger(pname); }
    @Override public boolean isEnabled(int cap) { return GL11.glIsEnabled(cap); }
    @Override public int genBuffer() { return delegate.genBuffer(); }
    @Override public void bindBuffer(int target, int buffer) { delegate.bindBuffer(target, buffer); }
    @Override public void bufferData(int target, long sizeBytes, int usage) { delegate.bufferData(target, sizeBytes, usage); }
    @Override public void bufferSubData(int target, long offsetBytes, ByteBuffer data) { delegate.bufferSubData(target, offsetBytes, data); }
    @Override public void deleteBuffer(int buffer) { delegate.deleteBuffer(buffer); }
    @Override public int genVertexArray() { return delegate.genVertexArray(); }
    @Override public void bindVertexArray(int vao) { delegate.bindVertexArray(vao); }
    @Override public void deleteVertexArray(int vao) { delegate.deleteVertexArray(vao); }
    @Override public void enableVertexAttribArray(int location) { delegate.enableVertexAttribArray(location); }
    @Override public void disableVertexAttribArray(int location) { delegate.disableVertexAttribArray(location); }
    @Override public int createShader(int stage) { return delegate.createShader(stage); }
    @Override public void shaderSource(int shader, String source) { delegate.shaderSource(shader, source); }
    @Override public void compileShader(int shader) { delegate.compileShader(shader); }
    @Override public int getShaderInt(int shader, int pname) { return delegate.getShaderInt(shader, pname); }
    @Override public String getShaderInfoLog(int shader) { return delegate.getShaderInfoLog(shader); }
    @Override public void deleteShader(int shader) { delegate.deleteShader(shader); }
    @Override public int createProgram() { return delegate.createProgram(); }
    @Override public void attachShader(int program, int shader) { delegate.attachShader(program, shader); }
    @Override public void linkProgram(int program) { delegate.linkProgram(program); }
    @Override public int getProgramInt(int program, int pname) { return delegate.getProgramInt(program, pname); }
    @Override public String getProgramInfoLog(int program) { return delegate.getProgramInfoLog(program); }
    @Override public void deleteProgram(int program) { delegate.deleteProgram(program); }
    @Override public void useProgram(int program) { delegate.useProgram(program); }
    @Override public int getUniformLocation(int program, String name) { return delegate.getUniformLocation(program, name); }
    @Override public void uniform1i(int location, int value) { delegate.uniform1i(location, value); }
    @Override public void uniform1f(int location, float value) { delegate.uniform1f(location, value); }
    @Override public void uniform3f(int location, float x, float y, float z) { delegate.uniform3f(location, x, y, z); }
    @Override public void uniformMatrix4fv(int location, FloatBuffer columnMajor16) { delegate.uniformMatrix4fv(location, columnMajor16); }
    @Override public void bindTexture(int target, int texture) { delegate.bindTexture(target, texture); }
    @Override public void enable(int cap) { delegate.enable(cap); }
    @Override public void disable(int cap) { delegate.disable(cap); }
    @Override public void blendFunc(int src, int dst) { delegate.blendFunc(src, dst); }
    @Override public void depthFunc(int func) { delegate.depthFunc(func); }
    @Override public void depthMask(boolean write) { delegate.depthMask(write); }
    @Override public void cullFace(int face) { delegate.cullFace(face); }
    @Override public void drawArrays(int mode, int firstVertex, int vertexCount) { delegate.drawArrays(mode, firstVertex, vertexCount); }
    @Override public void drawArraysInstanced(int mode, int firstVertex, int vertexCount, int instances) { delegate.drawArraysInstanced(mode, firstVertex, vertexCount, instances); }
    @Override public void drawElements(int mode, int indexCount, int indexType, long indexByteOffset) { delegate.drawElements(mode, indexCount, indexType, indexByteOffset); }
    @Override public int getError() { return delegate.getError(); }
    @Override public void drawElementsInstancedBaseVertex(int mode, int indexCount, int indexType, long indexByteOffset, int instances, int baseVertex) { delegate.drawElementsInstancedBaseVertex(mode, indexCount, indexType, indexByteOffset, instances, baseVertex); }
    @Override public void drawElementsBaseVertex(int mode, int indexCount, int indexType, long indexByteOffset, int baseVertex) { delegate.drawElementsBaseVertex(mode, indexCount, indexType, indexByteOffset, baseVertex); }
    @Override public void vertexAttribPointer(int location, int components, int type, boolean normalized, int strideBytes, long offsetBytes) { delegate.vertexAttribPointer(location, components, type, normalized, strideBytes, offsetBytes); }
    @Override public void activeTexture(int unit) { delegate.activeTexture(unit); }
}
