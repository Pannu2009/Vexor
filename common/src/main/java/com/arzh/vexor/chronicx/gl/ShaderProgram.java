package com.arzh.vexor.chronicx.gl;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * A linked vertex+fragment program with cached uniform locations.
 *
 * <p>Lifetime rules, chosen so a failed build never leaks driver objects:
 * both shader objects are deleted as soon as linking finishes (success or
 * failure — a linked program keeps its own copy), and if either compile or
 * the link fails, the program object is deleted before the exception
 * propagates. {@link #close()} is idempotent; using a closed program throws
 * instead of issuing calls against a recycled handle.
 *
 * <p>Uniform setters require the program to be bound via {@link #use()}
 * first (that is how GL works — uniforms belong to the current program).
 * A uniform the compiler optimised out has location -1; setting it is a
 * legal no-op in GL and stays one here, but {@link #hasUniform} lets
 * callers detect a misspelled name during development.
 */
public final class ShaderProgram implements AutoCloseable {

    private final Gl gl;
    private final String name;
    private int program;
    private final Map<String, Integer> uniformCache = new HashMap<>();
    private final FloatBuffer matrixScratch = FloatBuffer.allocate(16);

    private ShaderProgram(Gl gl, String name, int program) {
        this.gl = gl; this.name = name; this.program = program;
    }

    public static ShaderProgram compile(Gl gl, String name, String vertexSource, String fragmentSource) {
        if (gl == null || vertexSource == null || fragmentSource == null)
            throw new IllegalArgumentException("gl and both shader sources are required");
        int vs = compileStage(gl, Gl.VERTEX_SHADER, "vertex shader '" + name + "'", vertexSource);
        int fs;
        try {
            fs = compileStage(gl, Gl.FRAGMENT_SHADER, "fragment shader '" + name + "'", fragmentSource);
        } catch (RuntimeException e) {
            gl.deleteShader(vs);
            throw e;
        }
        int program = gl.createProgram();
        if (program == 0) {
            gl.deleteShader(vs); gl.deleteShader(fs);
            throw new GlException("glCreateProgram returned 0 for '" + name + "'");
        }
        gl.attachShader(program, vs);
        gl.attachShader(program, fs);
        gl.linkProgram(program);
        int linked = gl.getProgramInt(program, Gl.LINK_STATUS);
        String log = linked == 0 ? gl.getProgramInfoLog(program) : null;
        gl.deleteShader(vs);
        gl.deleteShader(fs);
        if (linked == 0) {
            gl.deleteProgram(program);
            throw new GlException.Shader("link program '" + name + "'", log);
        }
        return new ShaderProgram(gl, name, program);
    }

    private static int compileStage(Gl gl, int stage, String label, String source) {
        int shader = gl.createShader(stage);
        if (shader == 0) throw new GlException("glCreateShader returned 0 for " + label);
        gl.shaderSource(shader, source);
        gl.compileShader(shader);
        if (gl.getShaderInt(shader, Gl.COMPILE_STATUS) == 0) {
            String log = gl.getShaderInfoLog(shader);
            gl.deleteShader(shader);
            throw new GlException.Shader("compile " + label, log);
        }
        return shader;
    }

    /**
     * Inject {@code #define} lines immediately after the {@code #version}
     * line (GLSL requires #version first; defines before it are an error on
     * strict drivers). Used for shader variants — cutout vs translucent,
     * fog on/off — from one source file instead of near-duplicate files.
     */
    public static String withDefines(String source, String... defines) {
        if (source == null) throw new IllegalArgumentException("source is required");
        if (defines == null || defines.length == 0) return source;
        int nl = source.indexOf('\n');
        String first = (nl < 0 ? source : source.substring(0, nl)).trim();
        if (!first.startsWith("#version"))
            throw new IllegalArgumentException("GLSL source must start with a #version line, got: " + first);
        StringBuilder out = new StringBuilder(source.length() + defines.length * 24);
        out.append(source, 0, nl + 1);
        for (String d : defines) {
            if (d == null || d.trim().isEmpty() || d.contains("\n"))
                throw new IllegalArgumentException("bad define: " + d);
            out.append("#define ").append(d.trim()).append('\n');
        }
        out.append(source.substring(nl + 1));
        return out.toString();
    }

    public String name() { return name; }
    public int handle() { checkOpen(); return program; }
    public boolean isClosed() { return program == 0; }

    public void use() { checkOpen(); gl.useProgram(program); }

    public int uniformLocation(String uniform) {
        checkOpen();
        Integer cached = uniformCache.get(uniform);
        if (cached != null) return cached;
        int loc = gl.getUniformLocation(program, uniform);
        uniformCache.put(uniform, loc);
        return loc;
    }

    public boolean hasUniform(String uniform) { return uniformLocation(uniform) >= 0; }

    public void setInt(String uniform, int v) {
        int loc = uniformLocation(uniform);
        if (loc >= 0) gl.uniform1i(loc, v);
    }

    public void setFloat(String uniform, float v) {
        int loc = uniformLocation(uniform);
        if (loc >= 0) gl.uniform1f(loc, v);
    }

    public void setVec3(String uniform, float x, float y, float z) {
        int loc = uniformLocation(uniform);
        if (loc >= 0) gl.uniform3f(loc, x, y, z);
    }

    /** @param columnMajor16 exactly 16 floats, column-major (GL convention). */
    public void setMat4(String uniform, float[] columnMajor16) {
        if (columnMajor16 == null || columnMajor16.length != 16)
            throw new IllegalArgumentException("mat4 needs exactly 16 floats");
        int loc = uniformLocation(uniform);
        if (loc < 0) return;
        matrixScratch.clear();
        matrixScratch.put(columnMajor16);
        matrixScratch.flip();
        gl.uniformMatrix4fv(loc, matrixScratch);
    }

    @Override public void close() {
        if (program != 0) {
            gl.deleteProgram(program);
            program = 0;
            uniformCache.clear();
        }
    }

    private void checkOpen() {
        if (program == 0) throw new IllegalStateException("ShaderProgram '" + name + "' is closed");
    }
}
