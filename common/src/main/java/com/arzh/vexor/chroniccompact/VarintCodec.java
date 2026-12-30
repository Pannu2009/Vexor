package com.arzh.vexor.chroniccompact;

import java.util.Objects;

/**
 * Unsigned LEB128 varints + zigzag for signed values, and delta encoding
 * for cold int arrays. For cold/storage data; hot data should stay in
 * direct primitive arrays.
 *
 * <p>Corrupt input fails loudly: truncated varints, encodings longer than
 * 10 bytes, and 10th bytes carrying bits past bit 63 (which used to be
 * silently shifted away) all throw {@link IllegalArgumentException}.
 * Non-canonical padded encodings within 10 bytes are still accepted, since
 * some writers pad. {@link #decodeDeltas} also rejects a running value that
 * leaves int range instead of truncating it.
 */
public final class VarintCodec {
    private VarintCodec() {}

    public static int encodedLength(long unsigned) {
        int n = 1;
        while ((unsigned >>> 7) != 0) {
            unsigned >>>= 7;
            n++;
        }
        return n;
    }

    /**
     * Writes at {@code off}, returns bytes written. The whole encoding must
     * fit: room is checked before any byte is written, so a failed write
     * never leaves a partial varint in the buffer.
     */
    public static int writeUnsigned(byte[] out, int off, long v) {
        Objects.requireNonNull(out, "out");
        int len = encodedLength(v);
        if (off < 0 || off > out.length - len)
            throw new IndexOutOfBoundsException(
                    "varint of " + len + " bytes at " + off + " in " + out.length);
        int n = 0;
        while (true) {
            int b = (int) (v & 0x7F);
            v >>>= 7;
            if (v == 0) {
                out[off + n++] = (byte) b;
                return n;
            }
            out[off + n++] = (byte) (b | 0x80);
        }
    }

    public static long readUnsigned(byte[] in, int off, int[] consumed) {
        Objects.requireNonNull(in, "in");
        if (off < 0 || off >= in.length)
            throw new IllegalArgumentException("varint offset " + off + " in " + in.length);
        if (consumed != null && consumed.length == 0)
            throw new IllegalArgumentException("consumed must hold at least one int");
        long v = 0;
        int shift = 0, n = 0;
        while (true) {
            if (off + n >= in.length)
                throw new IllegalArgumentException("truncated varint");
            int b = in[off + n++] & 0xFF;
            if (shift == 63) {
                // 10th byte: only bit 63 is left, so payload must be 0 or 1
                // with no continuation bit.
                if (b > 1)
                    throw new IllegalArgumentException("varint overflows 64 bits");
                v |= (long) b << shift;
                break;
            }
            v |= ((long) (b & 0x7F)) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        if (consumed != null) consumed[0] = n;
        return v;
    }

    public static long zigzagEncode(long v) { return (v << 1) ^ (v >> 63); }
    public static long zigzagDecode(long v) { return (v >>> 1) ^ -(v & 1); }

    /**
     * Delta+zigzag varint encode. Returns a new exact-size array. Built in
     * a {@link ByteArrayList} so small-delta data (the common case: ids,
     * heights, palette indexes) does not transiently allocate the 5-bytes-
     * per-value worst case.
     */
    public static byte[] encodeDeltas(int[] values) {
        Objects.requireNonNull(values, "values");
        ByteArrayList out = new ByteArrayList(Math.max(16, Math.min(values.length * 2, 8192)));
        byte[] tmp = new byte[10];
        int prev = 0;
        for (int v : values) {
            int n = writeUnsigned(tmp, 0, zigzagEncode((long) v - prev));
            out.addAll(tmp, 0, n);
            prev = v;
        }
        return out.toArray();
    }

    public static int[] decodeDeltas(byte[] data, int count) {
        Objects.requireNonNull(data, "data");
        if (count < 0) throw new IllegalArgumentException("count " + count);
        int[] out = new int[count];
        int[] used = new int[1];
        int pos = 0;
        long prev = 0;
        for (int i = 0; i < count; i++) {
            prev += zigzagDecode(readUnsigned(data, pos, used));
            pos += used[0];
            if (prev < Integer.MIN_VALUE || prev > Integer.MAX_VALUE)
                throw new IllegalArgumentException("delta value out of int range: " + prev);
            out[i] = (int) prev;
        }
        return out;
    }
}
