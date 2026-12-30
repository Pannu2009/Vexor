package com.arzh.vexor.chronicx.gpu;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A FIFO staging queue for byte uploads into a GPU buffer.
 *
 * <p>Producers (mesh builders, texture loaders, per-frame uniform writers) enqueue
 * "copy these bytes to offset X" requests whenever they like; the render thread
 * drains the queue once per frame with {@link #flush(UploadTarget)}, turning many
 * scattered writes into one ordered batch the graphics API layer can issue as
 * buffer-sub-data calls, a staging-buffer copy, or whatever it prefers. This class
 * is deliberately API-agnostic: the actual write is the caller's
 * {@link UploadTarget}.
 *
 * <h2>Design choices</h2>
 * <ul>
 *   <li><b>Defensive copy on enqueue.</b> The source bytes are copied into the
 *       queue, so the producer may reuse or discard its array immediately. The
 *       copy is the price of a safe lifetime; a zero-copy variant would need the
 *       producer to guarantee the array stays untouched until flush, which is
 *       exactly the kind of contract that gets violated under deadline pressure.</li>
 *   <li><b>Bounded by bytes, with backpressure.</b> The queue holds at most
 *       {@code maxQueuedBytes}. {@link #offer(long, byte[], int, int)} returns
 *       {@code false} when full so producers can flush, drop, or retry;
 *       {@link #enqueue(long, byte[], int, int)} throws instead. An unbounded
 *       staging queue is a memory leak with extra steps.</li>
 *   <li><b>Strict FIFO, overlaps preserved.</b> Uploads are applied in enqueue
 *       order, so a later upload may intentionally overwrite part of an earlier
 *       one (patching a header after writing a body, for example). Nothing is
 *       reordered or deduplicated.</li>
 *   <li><b>Failure leaves the queue consistent.</b> {@link #flush(UploadTarget)}
 *       removes each upload only after its write succeeds. If the target throws,
 *       the failing upload and everything behind it stay queued for a retry,
 *       and uploads already written are gone (they are not replayed).</li>
 *   <li><b>Optional adjacent merge.</b> {@link #mergeAdjacent()} combines
 *       consecutive uploads whose destination ranges touch end-to-start into a
 *       single upload. Only queue neighbours are merged and order is preserved,
 *       so overwrite semantics are unchanged; it just reduces write-call count
 *       when a producer emitted one logical block in pieces.</li>
 * </ul>
 *
 * <p>Not thread-safe. If producers run on other threads, hand their finished
 * byte arrays to the render thread and enqueue there.
 */
public final class UploadQueue {

    /** Destination for flushed uploads, e.g. a wrapper around a GPU buffer. */
    public interface UploadTarget {
        /**
         * Write {@code length} bytes from {@code data[srcOffset .. srcOffset+length)}
         * to {@code destOffset} in the destination buffer.
         * Throwing leaves the upload queued (see class docs).
         */
        void write(long destOffset, byte[] data, int srcOffset, int length);
    }

    /**
     * An {@link UploadTarget} backed by a plain byte array: a CPU mirror of a
     * GPU buffer. Useful in tests and for debugging what a flush would produce.
     */
    public static final class ByteArrayTarget implements UploadTarget {
        private final byte[] buffer;

        public ByteArrayTarget(int capacityBytes) {
            if (capacityBytes <= 0) {
                throw new IllegalArgumentException("capacityBytes must be > 0, got "
                        + capacityBytes);
            }
            this.buffer = new byte[capacityBytes];
        }

        public int capacity() {
            return buffer.length;
        }

        /** The backing array itself (not a copy) so callers can inspect it. */
        public byte[] buffer() {
            return buffer;
        }

        @Override
        public void write(long destOffset, byte[] data, int srcOffset, int length) {
            if (destOffset < 0L || destOffset + length > buffer.length) {
                throw new IndexOutOfBoundsException("write [" + destOffset + ", "
                        + (destOffset + length) + ") outside target capacity "
                        + buffer.length);
            }
            System.arraycopy(data, srcOffset, buffer, (int) destOffset, length);
        }
    }

    /** One queued upload. The byte array is owned by the queue. */
    public static final class Upload {
        private final long sequence;
        private final long destOffset;
        private final byte[] data;

        private Upload(long sequence, long destOffset, byte[] data) {
            this.sequence = sequence;
            this.destOffset = destOffset;
            this.data = data;
        }

        /** Enqueue order within this queue, monotonically increasing. */
        public long sequence() {
            return sequence;
        }

        public long destOffset() {
            return destOffset;
        }

        public int length() {
            return data.length;
        }

        public long endOffset() {
            return destOffset + data.length;
        }

        @Override
        public String toString() {
            return "Upload{seq=" + sequence + ", dest=" + destOffset
                    + ", length=" + data.length + "}";
        }
    }

    /** Outcome of one {@link #flush(UploadTarget)} call. */
    public static final class FlushResult {
        public final int uploadsWritten;
        public final long bytesWritten;

        private FlushResult(int uploadsWritten, long bytesWritten) {
            this.uploadsWritten = uploadsWritten;
            this.bytesWritten = bytesWritten;
        }

        @Override
        public String toString() {
            return "FlushResult{uploads=" + uploadsWritten + ", bytes=" + bytesWritten + "}";
        }
    }

    private final long maxQueuedBytes;
    private final ArrayDeque<Upload> queue = new ArrayDeque<Upload>();
    private long queuedBytes = 0L;
    private long nextSequence = 1L;

    /**
     * @param maxQueuedBytes backpressure limit: total staged bytes the queue
     *                       will hold before refusing more. Must be &gt; 0.
     *                       Size it to a frame's upload budget (a few MiB is
     *                       typical for geometry streaming).
     */
    public UploadQueue(long maxQueuedBytes) {
        if (maxQueuedBytes <= 0L) {
            throw new IllegalArgumentException("maxQueuedBytes must be > 0, got "
                    + maxQueuedBytes);
        }
        this.maxQueuedBytes = maxQueuedBytes;
    }

    public long maxQueuedBytes() {
        return maxQueuedBytes;
    }

    public long pendingBytes() {
        return queuedBytes;
    }

    public int pendingCount() {
        return queue.size();
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    /** Enqueue a whole array. Returns false (queue unchanged) if it would overflow. */
    public boolean offer(long destOffset, byte[] data) {
        return offer(destOffset, data, 0, data == null ? 0 : data.length);
    }

    /**
     * Enqueue a copy of {@code data[srcOffset .. srcOffset+length)} destined for
     * {@code destOffset}. A zero-length upload is accepted as a no-op and not stored.
     *
     * @return true if queued; false if it would exceed {@code maxQueuedBytes}
     *         (in which case nothing is queued)
     */
    public boolean offer(long destOffset, byte[] data, int srcOffset, int length) {
        if (data == null) {
            throw new NullPointerException("data");
        }
        if (destOffset < 0L) {
            throw new IllegalArgumentException("destOffset must be >= 0, got " + destOffset);
        }
        if (srcOffset < 0 || length < 0 || srcOffset + length > data.length) {
            throw new IndexOutOfBoundsException("src range [" + srcOffset + ", "
                    + (srcOffset + length) + ") outside array length " + data.length);
        }
        if (length == 0) {
            return true;
        }
        if (queuedBytes + length > maxQueuedBytes) {
            return false;
        }
        byte[] copy = Arrays.copyOfRange(data, srcOffset, srcOffset + length);
        queue.addLast(new Upload(nextSequence++, destOffset, copy));
        queuedBytes += length;
        return true;
    }

    /** Like {@link #offer(long, byte[], int, int)} but throws when the queue is full. */
    public void enqueue(long destOffset, byte[] data, int srcOffset, int length) {
        if (!offer(destOffset, data, srcOffset, length)) {
            throw new IllegalStateException("upload queue full: pending " + queuedBytes
                    + " + " + length + " > max " + maxQueuedBytes);
        }
    }

    /** Convenience overload of {@link #enqueue(long, byte[], int, int)} for whole arrays. */
    public void enqueue(long destOffset, byte[] data) {
        if (data == null) {
            throw new NullPointerException("data");
        }
        enqueue(destOffset, data, 0, data.length);
    }

    /**
     * Convenience: allocate space in {@code arena} and queue {@code data} into it
     * in one step, the common "new mesh" path. If the queue cannot take the bytes,
     * the allocation is freed again so nothing leaks.
     *
     * @return the allocation, or {@code null} if the arena has no room or the
     *         queue is full
     */
    public BufferArena.Allocation allocateAndEnqueue(BufferArena arena, byte[] data,
                                                     long alignment) {
        if (arena == null) {
            throw new NullPointerException("arena");
        }
        if (data == null) {
            throw new NullPointerException("data");
        }
        if (data.length == 0) {
            throw new IllegalArgumentException("data must not be empty");
        }
        BufferArena.Allocation allocation = arena.allocate(data.length, alignment);
        if (allocation == null) {
            return null;
        }
        if (!offer(allocation.offset(), data)) {
            arena.free(allocation);
            return null;
        }
        return allocation;
    }

    /**
     * Merge consecutive uploads whose destination ranges touch end-to-start
     * ({@code next.destOffset == prev.endOffset}) into single uploads.
     * Order and overwrite semantics are preserved.
     *
     * @return how many uploads were absorbed into a predecessor
     */
    public int mergeAdjacent() {
        if (queue.size() < 2) {
            return 0;
        }
        List<Upload> merged = new ArrayList<Upload>(queue.size());
        int absorbed = 0;
        for (Upload upload : queue) {
            int lastIndex = merged.size() - 1;
            if (lastIndex >= 0 && merged.get(lastIndex).endOffset() == upload.destOffset) {
                Upload prev = merged.get(lastIndex);
                byte[] combined = Arrays.copyOf(prev.data, prev.data.length + upload.data.length);
                System.arraycopy(upload.data, 0, combined, prev.data.length, upload.data.length);
                merged.set(lastIndex, new Upload(prev.sequence, prev.destOffset, combined));
                absorbed++;
            } else {
                merged.add(upload);
            }
        }
        if (absorbed > 0) {
            queue.clear();
            queue.addAll(merged);
        }
        return absorbed;
    }

    /**
     * Write every queued upload to {@code target} in FIFO order, removing each
     * only after its write succeeds. If {@code target} throws, the exception
     * propagates and the failing upload plus everything behind it remain queued.
     */
    public FlushResult flush(UploadTarget target) {
        if (target == null) {
            throw new NullPointerException("target");
        }
        int written = 0;
        long bytes = 0L;
        Upload head;
        while ((head = queue.peekFirst()) != null) {
            target.write(head.destOffset, head.data, 0, head.data.length);
            queue.pollFirst();
            queuedBytes -= head.data.length;
            written++;
            bytes += head.data.length;
        }
        return new FlushResult(written, bytes);
    }

    /**
     * Drop all pending uploads without writing them.
     *
     * @return total bytes dropped
     */
    public long clear() {
        long dropped = queuedBytes;
        queue.clear();
        queuedBytes = 0L;
        return dropped;
    }
}
