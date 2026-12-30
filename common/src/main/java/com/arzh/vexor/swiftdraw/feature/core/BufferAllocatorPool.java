package com.arzh.vexor.swiftdraw.feature.core;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Render-thread pool of vertex buffer allocators. Batching needs many
 * short-lived allocators; pooling them avoids native-memory churn.
 * Allocators still borrowed at the end of the frame after they were
 * taken are reported as leaks and reclaimed; idle free allocators are
 * closed after a minute.
 */
public final class BufferAllocatorPool {

    private static final int INITIAL_CAPACITY = 256;
    private static final long IDLE_CLOSE_MILLIS = 60_000L;

    /** Free entries, most recently returned first. */
    private static final Deque<Entry> FREE = new ArrayDeque<>();
    /** Entries currently handed out, keyed by allocator identity. */
    private static final Map<ByteBufferBuilder, Entry> BORROWED = new IdentityHashMap<>();

    private BufferAllocatorPool() {
    }

    public static ByteBufferBuilder borrowBufferAllocator() {
        RenderSystem.assertOnRenderThread();
        Entry entry = FREE.pollFirst();
        if (entry == null || entry.allocator.pointer == 0L) {
            // Nothing pooled, or the pooled allocator was closed behind
            // our back; either way hand out a fresh one.
            entry = new Entry(new ByteBufferBuilder(INITIAL_CAPACITY));
        }
        entry.markBorrowed();
        BORROWED.put(entry.allocator, entry);
        return entry.allocator;
    }

    /** Returns an allocator to the pool; foreign or double returns are ignored. */
    public static void returnBufferAllocatorSafe(ByteBufferBuilder allocator) {
        RenderSystem.assertOnRenderThread();
        Entry entry = BORROWED.remove(allocator);
        if (entry == null) {
            return;
        }
        entry.markReturned();
        FREE.addFirst(entry);
    }

    public static int getSize() {
        return FREE.size() + BORROWED.size();
    }

    /** Frame-end housekeeping: leak reclaim and idle expiry. */
    public static void onEndFrame() {
        reclaimLeaks();
        expireIdle();
    }

    private static void reclaimLeaks() {
        Iterator<Entry> it = BORROWED.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (entry.survivedFrameEnd) {
                warnLeak(entry);
                it.remove();
            } else {
                entry.survivedFrameEnd = true;
            }
        }
    }

    private static void warnLeak(Entry entry) {
        SwiftDraw.LOGGER.warn("!!! Possible memory leak detected!!! "
            + "A buffer allocator was not returned to the pool. This is not a bug in vexor.");
        if (entry.allocationTrace != null) {
            SwiftDraw.LOGGER.warn("Allocation stack trace:");
            for (StackTraceElement element : entry.allocationTrace) {
                SwiftDraw.LOGGER.warn("\tat {}", element);
            }
        } else {
            SwiftDraw.LOGGER.warn("\t<No stack trace available. Enable "
                + "debug_only_detailed_memory_leak_detection in the config to get stack traces>");
        }
    }

    private static void expireIdle() {
        long now = System.currentTimeMillis();
        FREE.removeIf(entry -> {
            if (now - entry.lastAccessMillis <= IDLE_CLOSE_MILLIS) {
                return false;
            }
            entry.allocator.close();
            return true;
        });
    }

    private static final class Entry {
        final ByteBufferBuilder allocator;
        long lastAccessMillis = System.currentTimeMillis();
        boolean survivedFrameEnd;
        StackTraceElement[] allocationTrace;

        Entry(ByteBufferBuilder allocator) {
            this.allocator = allocator;
        }

        void markBorrowed() {
            lastAccessMillis = System.currentTimeMillis();
            survivedFrameEnd = false;
            allocationTrace = SwiftDraw.config.debug_only_detailed_memory_leak_detection
                ? Thread.currentThread().getStackTrace()
                : null;
        }

        void markReturned() {
            allocator.discard();
            survivedFrameEnd = false;
            allocationTrace = null;
            lastAccessMillis = System.currentTimeMillis();
        }
    }
}
