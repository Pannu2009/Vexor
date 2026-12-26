package com.arzh.vexor.client.render.vault;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One 4×4×4 block of section slots (64 payloads).
 *
 * <p>Bucket geometry is chosen in ARCHITECTURE.md: small enough that
 * whole-bucket eviction and upload batches stay bounded, and address math is
 * shifts. Bucket coordinates are section coordinates arithmetic-shifted
 * right by {@link #AXIS_SHIFT}; arithmetic shift is floor division, so
 * negative section coordinates land in the correct bucket. The slot index
 * packs the low two bits of each section axis: {@code x | y<<2 | z<<4}.
 *
 * <p>All slot-array access is guarded by the owning {@link SectionVault}'s
 * lock; this class only adds lock-free tick/pin counters so reads can update
 * LRU state without taking the write lock.
 */
public final class VaultBucket {

    /** Sections per bucket axis. 4 chosen per ARCHITECTURE.md. */
    public static final int AXIS_SECTIONS = 4;
    /** log2(AXIS_SECTIONS); bucket coord = section coord >> AXIS_SHIFT. */
    public static final int AXIS_SHIFT = 2;
    /** Slots per bucket: 4*4*4. */
    public static final int SLOT_COUNT = AXIS_SECTIONS * AXIS_SECTIONS * AXIS_SECTIONS;

    /**
     * Bits per axis in a packed bucket key. Minecraft's world border is just
     * under 30,000,000 blocks ≈ 1,875,000 sections, so bucket coordinates
     * (section/4) stay under 468,750 — well inside 21 signed bits
     * (±1,048,576). Y is far smaller in practice (world height limits).
     */
    static final int KEY_AXIS_BITS = 21;
    private static final long KEY_AXIS_MASK = (1L << KEY_AXIS_BITS) - 1;
    private static final int KEY_AXIS_MIN = -(1 << (KEY_AXIS_BITS - 1));
    private static final int KEY_AXIS_MAX = (1 << (KEY_AXIS_BITS - 1)) - 1;

    private final long key;
    private final MeshPayload[] slots = new MeshPayload[SLOT_COUNT];
    private final long[] generations = new long[SLOT_COUNT];
    private final AtomicLong lastTouchTick = new AtomicLong();
    private final AtomicInteger pinCount = new AtomicInteger();
    private int occupied; // guarded by vault lock

    VaultBucket(long key) {
        this.key = key;
    }

    public long key() {
        return key;
    }

    /** Bucket coordinate for a section coordinate (floor division by 4). */
    public static int bucketCoord(int sectionCoord) {
        return sectionCoord >> AXIS_SHIFT;
    }

    /** Slot index 0..63 for a section coordinate triple. Low bits only, so
     *  negative coordinates wrap correctly within their bucket. */
    public static int slotIndex(int sectionX, int sectionY, int sectionZ) {
        return (sectionX & (AXIS_SECTIONS - 1))
                | ((sectionY & (AXIS_SECTIONS - 1)) << AXIS_SHIFT)
                | ((sectionZ & (AXIS_SECTIONS - 1)) << (2 * AXIS_SHIFT));
    }

    /** Packs bucket coordinates into one long, 21 bits per axis. */
    public static long packKey(int bucketX, int bucketY, int bucketZ) {
        checkAxis(bucketX);
        checkAxis(bucketY);
        checkAxis(bucketZ);
        return (bucketX & KEY_AXIS_MASK)
                | ((bucketY & KEY_AXIS_MASK) << KEY_AXIS_BITS)
                | ((bucketZ & KEY_AXIS_MASK) << (2 * KEY_AXIS_BITS));
    }

    private static void checkAxis(int bucketCoord) {
        if (bucketCoord < KEY_AXIS_MIN || bucketCoord > KEY_AXIS_MAX) {
            throw new IllegalArgumentException(
                    "bucket coordinate outside packable range: " + bucketCoord);
        }
    }

    // --- slot access; caller (SectionVault) holds the vault lock ---

    MeshPayload slot(int index) {
        return slots[index];
    }

    long generation(int index) {
        return generations[index];
    }

    /** Stores payload, bumps generation, returns the previous payload. */
    MeshPayload store(int index, MeshPayload payload) {
        MeshPayload previous = slots[index];
        slots[index] = payload;
        generations[index]++;
        if (previous == null && payload != null) {
            occupied++;
        } else if (previous != null && payload == null) {
            occupied--;
        }
        return previous;
    }

    int occupied() {
        return occupied;
    }

    /** Sum of real payload bytes currently in this bucket. */
    long totalBytes() {
        long sum = 0;
        for (MeshPayload payload : slots) {
            if (payload != null) {
                sum += payload.byteSize();
            }
        }
        return sum;
    }

    // --- lock-free LRU / pin state ---

    void touch(long tick) {
        lastTouchTick.set(tick);
    }

    long lastTouchTick() {
        return lastTouchTick.get();
    }

    void pin() {
        pinCount.incrementAndGet();
    }

    void unpin() {
        if (pinCount.decrementAndGet() < 0) {
            pinCount.incrementAndGet();
            throw new IllegalStateException("unpin without matching pin, bucket " + key);
        }
    }

    boolean isPinned() {
        return pinCount.get() > 0;
    }
}
