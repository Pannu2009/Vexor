package com.arzh.vexor.client.render.host.gl;

import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * In-memory {@link GlBridge} for tests: no GL context, no GPU.
 *
 * <p>Buffers are real byte arrays, so uploads can be read back and checked
 * byte for byte. Fences never complete on their own — a test decides when
 * the "GPU" finishes via {@link #completeFence(int)},
 * {@link #completeAllFences()}, or {@link #setFencesCompleteImmediately}
 * for the always-done case. Every call is recorded in order so tests can
 * assert exact call sequences, not just end state.
 *
 * <p>Validation is deliberately strict (unknown handle, double drop,
 * out-of-bounds write/draw all throw): a fake that silently accepts misuse
 * would let executor/planner bugs pass here and fail on a real driver.
 * Handles and fence tokens start at 1; 0 is never valid, per the
 * {@link GlBridge} contract.
 */
public final class FakeGlBridge implements GlBridge {

    /** Operations recorded in the call log. */
    public enum Op {
        MAKE_BUFFER, DROP_BUFFER, WRITE_BUFFER,
        ISSUE_FENCE, FENCE_DONE, DROP_FENCE,
        DRAW_QUADS
    }

    /**
     * One recorded call. Field meaning by op:
     * MAKE_BUFFER(first=handle, second=capacityBytes);
     * DROP_BUFFER(first=handle);
     * WRITE_BUFFER(first=handle, second=destinationOffset, third=byteCount);
     * ISSUE_FENCE(first=token); FENCE_DONE(first=token, second=1 if done);
     * DROP_FENCE(first=token);
     * DRAW_QUADS(first=handle, second=firstVertex, third=quadCount).
     */
    public record Call(Op op, int first, int second, int third) {
    }

    private final Map<Integer, byte[]> buffers = new HashMap<>();
    private final Map<Integer, Boolean> fences = new HashMap<>(); // token -> done
    private final List<Call> calls = new ArrayList<>();
    private int nextBufferHandle = 1;
    private int nextFenceToken = 1;
    private boolean fencesCompleteImmediately;

    // ---- GlBridge ----

    @Override
    public int makeBuffer(int capacityBytes) {
        if (capacityBytes <= 0) {
            throw new IllegalArgumentException("capacityBytes must be positive, got " + capacityBytes);
        }
        int handle = nextBufferHandle++;
        buffers.put(handle, new byte[capacityBytes]);
        calls.add(new Call(Op.MAKE_BUFFER, handle, capacityBytes, 0));
        return handle;
    }

    @Override
    public void dropBuffer(int buffer) {
        requireBuffer(buffer);
        buffers.remove(buffer);
        calls.add(new Call(Op.DROP_BUFFER, buffer, 0, 0));
    }

    @Override
    public void writeBuffer(int buffer, int destinationOffset, ByteBuffer source) {
        byte[] target = requireBuffer(buffer);
        Objects.requireNonNull(source, "source");
        int byteCount = source.remaining();
        if (destinationOffset < 0 || destinationOffset + byteCount > target.length) {
            throw new IndexOutOfBoundsException(
                    "write of " + byteCount + " bytes at " + destinationOffset
                            + " exceeds buffer " + buffer + " capacity " + target.length);
        }
        // Copy through a duplicate so the caller's position/limit are
        // untouched and nothing of the caller's buffer is retained.
        ByteBuffer view = source.duplicate();
        view.get(target, destinationOffset, byteCount);
        calls.add(new Call(Op.WRITE_BUFFER, buffer, destinationOffset, byteCount));
    }

    @Override
    public int issueFence() {
        int token = nextFenceToken++;
        fences.put(token, fencesCompleteImmediately);
        calls.add(new Call(Op.ISSUE_FENCE, token, 0, 0));
        return token;
    }

    @Override
    public boolean fenceDone(int fenceToken) {
        Boolean done = fences.get(fenceToken);
        if (done == null) {
            throw new IllegalArgumentException("unknown fence token " + fenceToken);
        }
        calls.add(new Call(Op.FENCE_DONE, fenceToken, done ? 1 : 0, 0));
        return done;
    }

    @Override
    public void dropFence(int fenceToken) {
        if (fences.remove(fenceToken) == null) {
            throw new IllegalArgumentException("unknown fence token " + fenceToken);
        }
        calls.add(new Call(Op.DROP_FENCE, fenceToken, 0, 0));
    }

    @Override
    public void drawQuads(int vertexBuffer, int firstVertex, int quadCount) {
        byte[] target = requireBuffer(vertexBuffer);
        if (firstVertex < 0 || firstVertex % 4 != 0) {
            throw new IllegalArgumentException(
                    "firstVertex must be a non-negative quad boundary, got " + firstVertex);
        }
        if (quadCount <= 0) {
            throw new IllegalArgumentException("quadCount must be positive, got " + quadCount);
        }
        long endBytes = (long) (firstVertex + quadCount * 4) * QuadVertexLayout.STRIDE_BYTES;
        if (endBytes > target.length) {
            throw new IndexOutOfBoundsException(
                    "draw of " + quadCount + " quads from vertex " + firstVertex
                            + " ends at byte " + endBytes + ", buffer capacity " + target.length);
        }
        calls.add(new Call(Op.DRAW_QUADS, vertexBuffer, firstVertex, quadCount));
    }

    // ---- test controls ----

    /** Marks one fence complete, as if the GPU reached it. */
    public void completeFence(int fenceToken) {
        if (!fences.containsKey(fenceToken)) {
            throw new IllegalArgumentException("unknown fence token " + fenceToken);
        }
        fences.put(fenceToken, true);
    }

    /** Marks every live fence complete. */
    public void completeAllFences() {
        fences.replaceAll((token, done) -> true);
    }

    /**
     * When true, newly issued fences are already complete. Existing fences
     * are unaffected. Default false: fences complete only when told to.
     */
    public void setFencesCompleteImmediately(boolean completeImmediately) {
        this.fencesCompleteImmediately = completeImmediately;
    }

    // ---- inspection ----

    /** Every recorded call, in order. Unmodifiable copy. */
    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Only the DRAW_QUADS calls, in order. */
    public List<Call> drawCalls() {
        List<Call> draws = new ArrayList<>();
        for (Call call : calls) {
            if (call.op() == Op.DRAW_QUADS) {
                draws.add(call);
            }
        }
        return List.copyOf(draws);
    }

    /** Forgets the call log; buffers and fences are untouched. */
    public void clearCalls() {
        calls.clear();
    }

    /** Copy of a buffer's current bytes, for upload read-back checks. */
    public byte[] bufferBytes(int buffer) {
        return requireBuffer(buffer).clone();
    }

    public int bufferCapacity(int buffer) {
        return requireBuffer(buffer).length;
    }

    public int liveBufferCount() {
        return buffers.size();
    }

    public int liveFenceCount() {
        return fences.size();
    }

    private byte[] requireBuffer(int buffer) {
        byte[] target = buffers.get(buffer);
        if (target == null) {
            throw new IllegalArgumentException("unknown buffer handle " + buffer);
        }
        return target;
    }
}
