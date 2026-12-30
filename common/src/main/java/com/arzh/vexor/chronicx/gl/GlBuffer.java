package com.arzh.vexor.chronicx.gl;

import com.arzh.vexor.chronicx.gpu.UploadQueue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * One GL buffer object with a fixed capacity, fed by the Phase 1
 * {@link UploadQueue}: this class <em>is</em> the queue's upload target, so
 * {@code queue.flush(glBuffer)} turns staged byte ranges into
 * {@code glBufferSubData} calls. The Phase 1 {@code BufferArena} decides
 * offsets inside {@link #capacityBytes()}; this class only owns the driver
 * handle and refuses writes that would land outside the allocation —
 * an out-of-range sub-data write is undefined behaviour on some drivers,
 * so it is checked on the CPU where the error message can say by how much.
 */
public final class GlBuffer implements UploadQueue.UploadTarget, AutoCloseable {

    public enum Usage {
        STREAM(Gl.STREAM_DRAW), STATIC(Gl.STATIC_DRAW), DYNAMIC(Gl.DYNAMIC_DRAW);
        final int glValue;
        Usage(int glValue) { this.glValue = glValue; }
    }

    private final Gl gl;
    private final int target;
    private final long capacityBytes;
    private int handle;

    private GlBuffer(Gl gl, int target, long capacityBytes, int handle) {
        this.gl = gl; this.target = target;
        this.capacityBytes = capacityBytes; this.handle = handle;
    }

    public static GlBuffer allocate(Gl gl, int target, long capacityBytes, Usage usage) {
        if (gl == null || usage == null) throw new IllegalArgumentException("gl and usage are required");
        if (target != Gl.ARRAY_BUFFER && target != Gl.ELEMENT_ARRAY_BUFFER)
            throw new IllegalArgumentException("unsupported buffer target: 0x" + Integer.toHexString(target));
        if (capacityBytes <= 0) throw new IllegalArgumentException("capacity must be > 0, got " + capacityBytes);
        int handle = gl.genBuffer();
        if (handle == 0) throw new GlException("glGenBuffers returned 0");
        gl.bindBuffer(target, handle);
        gl.bufferData(target, capacityBytes, usage.glValue);
        return new GlBuffer(gl, target, capacityBytes, handle);
    }

    public static GlBuffer vertexBuffer(Gl gl, long capacityBytes, Usage usage) {
        return allocate(gl, Gl.ARRAY_BUFFER, capacityBytes, usage);
    }

    public static GlBuffer indexBuffer(Gl gl, long capacityBytes, Usage usage) {
        return allocate(gl, Gl.ELEMENT_ARRAY_BUFFER, capacityBytes, usage);
    }

    public int handle() { checkOpen(); return handle; }
    public int target() { return target; }
    public long capacityBytes() { return capacityBytes; }
    public boolean isClosed() { return handle == 0; }

    public void bind() { checkOpen(); gl.bindBuffer(target, handle); }

    /** UploadQueue.UploadTarget: one staged range -> one glBufferSubData. */
    @Override public void write(long destOffset, byte[] data, int srcOffset, int length) {
        checkRange(destOffset, length);
        if (data == null || srcOffset < 0 || length < 0 || srcOffset + length > data.length)
            throw new IllegalArgumentException("source range [" + srcOffset + ", +"
                    + length + ") outside byte[" + (data == null ? -1 : data.length) + "]");
        if (length == 0) return;
        ByteBuffer buf = ByteBuffer.allocateDirect(length).order(ByteOrder.nativeOrder());
        buf.put(data, srcOffset, length);
        buf.flip();
        upload(destOffset, buf);
    }

    /** Direct-buffer upload; consumes {@code data} from position to limit. */
    public void upload(long destOffset, ByteBuffer data) {
        checkOpen();
        if (data == null) throw new IllegalArgumentException("data is required");
        checkRange(destOffset, data.remaining());
        if (data.remaining() == 0) return;
        bind();
        gl.bufferSubData(target, destOffset, data);
    }

    private void checkRange(long destOffset, long length) {
        checkOpen();
        if (destOffset < 0 || length < 0 || destOffset + length > capacityBytes)
            throw new IndexOutOfBoundsException("write [" + destOffset + ", +"
                    + length + ") outside buffer capacity " + capacityBytes);
    }

    @Override public void close() {
        if (handle != 0) {
            gl.deleteBuffer(handle);
            handle = 0;
        }
    }

    private void checkOpen() {
        if (handle == 0) throw new IllegalStateException("GlBuffer is closed");
    }
}
