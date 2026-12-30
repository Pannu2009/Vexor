package com.arzh.vexor.chroniccompact;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lane #3 compact-storage behaviour: primitive collections must keep exact
 * semantics (bounds, removal, resize, equals/hash) while storing plain
 * numbers. Basic happy paths also live in SchedulerCacheRegressionTest;
 * this file covers the new types and the hardened edges.
 */
@Timeout(60)
class CompactStorageTest {

    // ---------- LongIntMap ----------

    @Test
    void longIntMapPackedPosKeysSurviveGrowthRemovalAndReinsert() {
        var map = new LongIntMap();
        assertEquals(-1, map.get(123L, -1));
        assertEquals(-1, map.put(Long.MIN_VALUE, 7, -1));
        assertEquals(7, map.put(Long.MIN_VALUE, 8, -1));
        assertEquals(-1, map.put(Long.MAX_VALUE, -1, -1)); // -1 is a real value
        assertTrue(map.containsKey(Long.MAX_VALUE));
        assertEquals(-1, map.get(Long.MAX_VALUE, 99));

        for (int i = 0; i < 20_000; i++) {
            long key = PackedPos.pack(i - 10_000, (i % 64) - 32, 10_000 - i);
            assertEquals(-1, map.put(key, i, -1));
        }
        assertEquals(20_002, map.size());
        for (int i = 0; i < 20_000; i++) {
            long key = PackedPos.pack(i - 10_000, (i % 64) - 32, 10_000 - i);
            assertEquals(i, map.get(key, -1));
        }
        // Remove every other entry, then reinsert with new values (tombstones).
        for (int i = 0; i < 20_000; i += 2) {
            long key = PackedPos.pack(i - 10_000, (i % 64) - 32, 10_000 - i);
            assertTrue(map.remove(key));
            assertFalse(map.remove(key));
            assertFalse(map.containsKey(key));
        }
        for (int i = 0; i < 20_000; i += 2) {
            long key = PackedPos.pack(i - 10_000, (i % 64) - 32, 10_000 - i);
            assertEquals(-1, map.put(key, i + 1_000_000, -1));
            assertEquals(i + 1_000_000, map.get(key, -1));
        }
        AtomicInteger seen = new AtomicInteger();
        AtomicLong sum = new AtomicLong();
        map.forEach((k, v) -> { seen.incrementAndGet(); sum.addAndGet(v); });
        assertEquals(map.size(), seen.get());
        assertTrue(sum.get() > 0);
    }

    @Test
    void longIntMapBoundEqualsHashTrimAndAddTo() {
        var map = new LongIntMap(4, 3);
        map.put(1L, 10, 0);
        map.put(2L, 20, 0);
        map.put(3L, 30, 0);
        assertEquals(10, map.put(1L, 11, 0), "overwrite at bound still works");
        assertThrows(IllegalStateException.class, () -> map.put(4L, 40, 0));
        assertEquals(3, map.size());
        assertTrue(map.remove(3L));
        assertEquals(0, map.put(4L, 40, 0), "removal frees bound room");

        var same = new LongIntMap();
        same.put(4L, 40, 0);
        same.put(2L, 20, 0);
        same.put(1L, 11, 0);
        assertEquals(map, same);
        assertEquals(map.hashCode(), same.hashCode());
        same.put(2L, 21, 0);
        assertNotEquals(map, same);
        assertNotEquals(map, "not a map");
        assertNotEquals(map, null);

        // addTo on an existing key works at the bound; a new key does not.
        assertEquals(16, map.addTo(1L, 5, 0));
        assertThrows(IllegalStateException.class, () -> map.addTo(9L, 5, 0));
        assertEquals(5, same.addTo(9L, 5, 0)); // absent: def+delta
        assertEquals(8, same.addTo(9L, 3, 0));
    }

    @Test
    void longIntMapTrimShrinksAndConstructorValidates() {
        var map = new LongIntMap(4096);
        for (int i = 0; i < 100; i++) map.put(i, i, -1);
        int bigCap = map.capacity();
        long bigBytes = map.retainedBytes();
        for (int i = 10; i < 100; i++) map.remove(i);
        map.trimToSize();
        assertTrue(map.capacity() < bigCap);
        assertTrue(map.retainedBytes() < bigBytes);
        for (int i = 0; i < 10; i++) assertEquals(i, map.get(i, -1));
        assertEquals(13L * map.capacity(), map.retainedBytes());

        assertThrows(IllegalArgumentException.class, () -> new LongIntMap(-1));
        assertThrows(IllegalArgumentException.class, () -> new LongIntMap(Integer.MAX_VALUE));
        map.clear();
        assertTrue(map.isEmpty());
        assertEquals(0, map.put(5L, 5, 0));
    }

    // ---------- LongSet / IntSet / IntIntMap hardening ----------

    @Test
    void longSetBoundEqualsHashTrim() {
        var set = new LongSet(4, 3);
        assertTrue(set.add(Long.MIN_VALUE));
        assertFalse(set.add(Long.MIN_VALUE));
        assertTrue(set.add(0L));
        assertTrue(set.add(Long.MAX_VALUE));
        assertFalse(set.add(0L), "duplicate at bound returns false, no throw");
        assertThrows(IllegalStateException.class, () -> set.add(1L));
        assertTrue(set.remove(0L));
        assertTrue(set.add(1L));

        var same = new LongSet();
        same.add(1L);
        same.add(Long.MAX_VALUE);
        same.add(Long.MIN_VALUE);
        assertEquals(set, same);
        assertEquals(set.hashCode(), same.hashCode());
        long[] arr = set.toArray();
        Arrays.sort(arr);
        assertArrayEquals(new long[]{Long.MIN_VALUE, 1L, Long.MAX_VALUE}, arr);

        var big = new LongSet(4096);
        for (int i = 0; i < 5000; i++) assertTrue(big.add(i * 31L));
        for (int i = 0; i < 5000; i++) assertTrue(big.contains(i * 31L));
        for (int i = 100; i < 5000; i++) big.remove(i * 31L);
        int cap = big.capacity();
        big.trimToSize();
        assertTrue(big.capacity() < cap);
        assertEquals(100, big.size());
        assertEquals(9L * big.capacity(), big.retainedBytes());
    }

    @Test
    void intCollectionsBoundEqualsHashTrim() {
        var map = new IntIntMap(4, 2);
        map.put(1, 10, 0);
        map.put(2, 20, 0);
        assertEquals(10, map.put(1, 11, 0));
        assertThrows(IllegalStateException.class, () -> map.put(3, 30, 0));
        assertEquals(16, map.addTo(1, 5, 0));
        var sameMap = new IntIntMap();
        sameMap.put(2, 20, 0);
        sameMap.put(1, 16, 0);
        assertEquals(map, sameMap);
        assertEquals(map.hashCode(), sameMap.hashCode());
        assertThrows(IllegalArgumentException.class, () -> new IntIntMap(-5));

        var set = new IntSet(4, 2);
        assertTrue(set.add(Integer.MIN_VALUE));
        assertTrue(set.add(7));
        assertFalse(set.add(7));
        assertThrows(IllegalStateException.class, () -> set.add(8));
        var sameSet = new IntSet();
        sameSet.add(7);
        sameSet.add(Integer.MIN_VALUE);
        assertEquals(set, sameSet);
        assertEquals(set.hashCode(), sameSet.hashCode());

        var grown = new IntSet();
        for (int i = 0; i < 5000; i++) grown.add(i);
        for (int i = 10; i < 5000; i++) grown.remove(i);
        int cap = grown.capacity();
        grown.trimToSize();
        assertTrue(grown.capacity() < cap);
        assertEquals(10, grown.size());
        for (int i = 0; i < 10; i++) assertTrue(grown.contains(i));
    }

    @Test
    void hashTablesMatchBoxedReferenceUnderRandomOps() {
        // Differential check against java.util boxed collections: same op
        // stream, same observable contents. This is the resize/tombstone proof.
        var rnd = new Random(42);
        var map = new LongIntMap(16, 0);
        var ref = new java.util.HashMap<Long, Integer>();
        var set = new LongSet(16, 0);
        var refSet = new HashSet<Long>();
        for (int op = 0; op < 60_000; op++) {
            long key = rnd.nextInt(4000) - 2000;
            switch (rnd.nextInt(4)) {
                case 0 -> {
                    int v = rnd.nextInt();
                    Integer old = ref.put(key, v);
                    assertEquals(old == null ? Integer.MIN_VALUE : old,
                            map.put(key, v, Integer.MIN_VALUE));
                }
                case 1 -> assertEquals(ref.remove(key) != null, map.remove(key));
                case 2 -> assertEquals(refSet.add(key), set.add(key));
                default -> assertEquals(refSet.remove(key), set.remove(key));
            }
        }
        assertEquals(ref.size(), map.size());
        assertEquals(refSet.size(), set.size());
        ref.forEach((k, v) -> assertEquals(v.intValue(), map.get(k, Integer.MIN_VALUE)));
        refSet.forEach(k -> assertTrue(set.contains(k)));
    }

    // ---------- PackedBitSet ----------

    @Test
    void packedBitSetBasicsAndSavings() {
        var bits = new PackedBitSet(8000);
        assertEquals(1000, bits.retainedBytes(), "8000 booleans in 1000 bytes, not 8000");
        assertTrue(bits.isEmpty());
        bits.set(0);
        bits.set(63);
        bits.set(64);
        bits.set(7999);
        assertTrue(bits.get(0) && bits.get(63) && bits.get(64) && bits.get(7999));
        assertFalse(bits.get(1));
        assertEquals(4, bits.cardinality());
        assertEquals(0, bits.nextSetBit(0));
        assertEquals(63, bits.nextSetBit(1));
        assertEquals(64, bits.nextSetBit(64));
        assertEquals(7999, bits.nextSetBit(65));
        assertEquals(-1, bits.nextSetBit(8000));
        bits.flip(0);
        assertFalse(bits.get(0));
        bits.set(63, false);
        assertEquals(2, bits.cardinality());
        bits.clearAll();
        assertTrue(bits.isEmpty());
        assertThrows(IndexOutOfBoundsException.class, () -> bits.get(8000));
        assertThrows(IndexOutOfBoundsException.class, () -> bits.set(-1));
        assertThrows(IllegalArgumentException.class, () -> new PackedBitSet(-1));
        assertThrows(IllegalArgumentException.class,
                () -> new PackedBitSet(PackedBitSet.MAX_BITS + 1));
    }

    @Test
    void packedBitSetBinaryOpsEqualsAndGrowth() {
        var a = new PackedBitSet(130); // not a multiple of 64: phantom bits must stay zero
        var b = new PackedBitSet(130);
        a.set(129);
        a.set(5);
        b.set(129);
        b.set(6);
        var or = new PackedBitSet(130);
        or.or(a);
        or.or(b);
        assertEquals(3, or.cardinality());
        assertTrue(or.get(5) && or.get(6) && or.get(129));

        var and = new PackedBitSet(130);
        and.or(a);
        and.and(b);
        assertEquals(1, and.cardinality());
        assertTrue(and.get(129));

        var xor = new PackedBitSet(130);
        xor.or(a);
        xor.xor(b);
        assertEquals(2, xor.cardinality());
        assertFalse(xor.get(129));

        var andNot = new PackedBitSet(130);
        andNot.or(a);
        andNot.andNot(b);
        assertEquals(1, andNot.cardinality());
        assertTrue(andNot.get(5));

        var copy = new PackedBitSet(130);
        copy.or(a);
        assertEquals(a, copy);
        assertEquals(a.hashCode(), copy.hashCode());
        assertNotEquals(a, new PackedBitSet(131));
        assertThrows(IllegalArgumentException.class, () -> a.or(new PackedBitSet(64)));

        long[] words = a.toLongArray();
        words[0] = -1L;
        assertFalse(a.get(0), "toLongArray is a copy");

        a.ensureCapacity(1000);
        assertEquals(1000, a.capacity());
        assertTrue(a.get(5) && a.get(129), "growth preserves bits");
        a.set(999);
        assertEquals(3, a.cardinality());
        a.ensureCapacity(10); // never shrinks
        assertEquals(1000, a.capacity());
    }

    // ---------- Lists ----------

    @Test
    void byteListSemanticsAndBound() {
        var list = new ByteArrayList(2, 4);
        list.add((byte) 1);
        list.addAll(new byte[]{2, 3});
        list.add((byte) 4);
        assertThrows(IllegalStateException.class, () -> list.add((byte) 5));
        assertArrayEquals(new byte[]{1, 2, 3, 4}, list.toArray());
        assertEquals(2, list.removeAt(1));
        assertArrayEquals(new byte[]{1, 3, 4}, list.toArray());
        assertEquals(1, list.swapRemove(0));
        assertEquals(4, list.get(0));
        assertEquals(3, list.removeLast());
        assertEquals(1, list.size());

        var x = new ByteArrayList();
        x.addAll(new byte[]{9, 8, 7});
        var y = new ByteArrayList(16);
        y.add((byte) 9);
        y.addAll(new byte[]{8, 7, 6});
        y.removeLast();
        assertEquals(x, y);
        assertEquals(x.hashCode(), y.hashCode());
        assertThrows(IndexOutOfBoundsException.class, () -> x.get(3));
        assertThrows(NullPointerException.class, () -> x.addAll((byte[]) null));
    }

    @Test
    void intAndLongListEqualsRemoveAtBound() {
        var a = new IntArrayList(0, 5);
        a.addAll(new int[]{3, 1, 2});
        var b = new IntArrayList();
        b.add(3);
        b.addAll(a); // 3,3,1,2 — not equal yet
        assertNotEquals(a, b);
        assertEquals(3, b.removeAt(0));
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        a.addAll(new int[]{4, 5});
        assertThrows(IllegalStateException.class, () -> a.add(6));
        assertThrows(IllegalStateException.class, () -> a.addAll(new int[]{6}));
        assertEquals(5, a.size(), "failed addAll added nothing");
        assertEquals(4L * a.capacity(), a.retainedBytes());

        var longs = new LongArrayList(2, 3);
        longs.addAll(new long[]{10L, Long.MIN_VALUE});
        longs.add(30L);
        assertThrows(IllegalStateException.class, () -> longs.add(40L));
        assertEquals(1, longs.indexOf(Long.MIN_VALUE));
        assertEquals(Long.MIN_VALUE, longs.removeAt(1));
        assertArrayEquals(new long[]{10L, 30L}, longs.toArray());
        var longs2 = new LongArrayList();
        longs2.addAll(longs);
        assertEquals(longs, longs2);
        assertEquals(longs.hashCode(), longs2.hashCode());
    }

    // ---------- IdInterner ----------

    @Test
    void idInternerDeboxedBoundAndGrowth() {
        var interner = new IdInterner<String>(4, 3);
        assertEquals(0, interner.intern("a"));
        assertEquals(0, interner.intern(new String("a")));
        assertEquals(1, interner.intern("b"));
        assertEquals(2, interner.intern("c"));
        assertEquals(0, interner.intern("a"), "existing value at bound still resolves");
        assertThrows(IllegalStateException.class, () -> interner.intern("d"));
        assertEquals(-1, interner.idOf("d"));
        assertEquals(-1, interner.idOf(null));
        assertThrows(NullPointerException.class, () -> interner.intern(null));
        assertEquals(List.of("a", "b", "c"), interner.values());
        assertEquals("b", interner.value(1));
        assertThrows(IndexOutOfBoundsException.class, () -> interner.value(3));
        assertThrows(IllegalArgumentException.class, () -> new IdInterner<String>(0));

        var big = new IdInterner<String>();
        for (int i = 0; i < 50_000; i++) assertEquals(i, big.intern("k" + i));
        for (int i = 0; i < 50_000; i++) {
            assertEquals(i, big.idOf("k" + i));
            assertEquals("k" + i, big.value(i));
        }
        assertEquals(IdInterner.DEFAULT_MAX_ENTRIES, big.maxEntries());
        big.clear();
        assertEquals(0, big.size());
        assertEquals(-1, big.idOf("k0"));
        assertEquals(0, big.intern("fresh"));
    }

    // ---------- SectionStore ----------

    @Test
    void sectionStoreCompactBiomeColumn() {
        var store = new SectionStore();
        int r0 = store.add(10, SectionStore.MAX_BIOME_ID, 15, SectionStore.FLAG_DIRTY);
        int r1 = store.add(11, 0, 0, SectionStore.FLAG_LOADED);
        assertEquals(65535, store.biomeId(r0));
        assertEquals(0, store.biomeId(r1));
        assertThrows(IllegalArgumentException.class, () -> store.add(1, 65536, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> store.add(1, -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> store.setBiomeId(r0, 70_000));
        store.setBiomeId(r0, 42);
        assertEquals(42, store.biomeId(r0));
        store.setFlags(r0, SectionStore.FLAG_TICKING | SectionStore.FLAG_DIRTY);
        assertTrue(store.hasFlag(r0, SectionStore.FLAG_TICKING));

        // 11 bytes/row of columns at capacity (4 state + 2 biome + 4 flags + 1 light).
        assertEquals(11L * store.capacity(), store.retainedBytes());

        // Growth past initial capacity keeps every column aligned.
        for (int i = 0; i < 500; i++) store.add(i, i % 100, i % 16, i);
        assertEquals(502, store.size());
        assertEquals(499, store.stateId(501));
        assertEquals(99, store.biomeId(501));
        assertEquals(499 % 16, store.light(501));
        store.swapRemove(0);
        assertEquals(499, store.stateId(0), "last row moved into the gap");
        assertEquals(501, store.size());
        int cap = store.capacity();
        while (store.size() > 4) store.swapRemove(store.size() - 1);
        store.trimCapacity();
        assertTrue(store.capacity() < cap);
        assertEquals(4, store.size());
    }

    @Test
    void sectionStoreKeyedByPackedPosViaLongIntMap() {
        // The intended integration: packed section pos -> dense row, no boxing.
        var store = new SectionStore();
        var rows = new LongIntMap(64, 1024);
        for (int i = 0; i < 100; i++) {
            long section = PackedPos.sectionOf(PackedPos.pack(i * 16, 64, -i * 16));
            int row = store.add(1000 + i, i, 15, SectionStore.FLAG_LOADED);
            assertEquals(-1, rows.put(section, row, -1));
        }
        long probe = PackedPos.sectionOf(PackedPos.pack(50 * 16, 64, -50 * 16));
        int row = rows.get(probe, -1);
        assertEquals(50, row);
        assertEquals(1050, store.stateId(row));
        assertEquals(-1, rows.get(PackedPos.pack(9999, 0, 9999), -1));
    }

    // ---------- VarintCodec hardening ----------

    @Test
    void varintRejectsOverflowAndPartialWrites() {
        int[] consumed = new int[1];
        // 10 bytes of 0xFF: payload bits past bit 63 must not be dropped.
        byte[] overflow = new byte[10];
        Arrays.fill(overflow, (byte) 0xFF);
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.readUnsigned(overflow, 0, consumed));
        // Continuation bit on the 10th byte.
        byte[] tooLong = {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80,
                (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x82};
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.readUnsigned(tooLong, 0, consumed));
        // Exact Long.MAX_VALUE / -1L encodings still roundtrip.
        for (long v : new long[]{0, 1, 127, 128, Long.MAX_VALUE, -1L, Long.MIN_VALUE}) {
            byte[] buf = new byte[10];
            int n = VarintCodec.writeUnsigned(buf, 0, v);
            assertEquals(v, VarintCodec.readUnsigned(buf, 0, consumed));
            assertEquals(n, consumed[0]);
        }
        // Write that does not fit leaves the buffer untouched.
        byte[] small = {1, 2, 3};
        assertThrows(IndexOutOfBoundsException.class,
                () -> VarintCodec.writeUnsigned(small, 1, Long.MAX_VALUE));
        assertArrayEquals(new byte[]{1, 2, 3}, small);
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.readUnsigned(small, -1, null));
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.readUnsigned(small, 3, null));
        // Padded (non-canonical) encoding within 10 bytes still reads.
        assertEquals(0, VarintCodec.readUnsigned(new byte[]{(byte) 0x80, 0}, 0, consumed));
        assertEquals(2, consumed[0]);
    }

    @Test
    void deltaCodecExactSizeAndCorruptionChecks() {
        int[] values = new int[1000];
        for (int i = 0; i < values.length; i++) values[i] = i; // delta +1 each
        byte[] encoded = VarintCodec.encodeDeltas(values);
        assertTrue(encoded.length < values.length * 2,
                "small deltas stay small: " + encoded.length);
        assertArrayEquals(values, VarintCodec.decodeDeltas(encoded, values.length));
        assertArrayEquals(new int[0], VarintCodec.decodeDeltas(new byte[0], 0));
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.decodeDeltas(encoded, -1));
        // Hand-built corrupt stream: delta of +2^31 leaves int range.
        byte[] tmp = new byte[10];
        int n = VarintCodec.writeUnsigned(tmp, 0,
                VarintCodec.zigzagEncode(1L << 31));
        byte[] corrupt = Arrays.copyOf(tmp, n);
        assertThrows(IllegalArgumentException.class,
                () -> VarintCodec.decodeDeltas(corrupt, 1));
    }

    // ---------- ScratchBuffers bounds ----------

    @Test
    void scratchBuffersCapsAndZeroedVariants() {
        var scratch = ScratchBuffers.current();
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> scratch.ints(ScratchBuffers.MAX_INTS + 1));
            assertThrows(IllegalArgumentException.class,
                    () -> scratch.longs(ScratchBuffers.MAX_LONGS + 1));
            assertThrows(IllegalArgumentException.class,
                    () -> scratch.bytes(ScratchBuffers.MAX_BYTES + 1));
            assertThrows(IllegalArgumentException.class, () -> scratch.ints(-1));
            assertThrows(IllegalArgumentException.class,
                    () -> scratch.releaseOversized(-1, 0));

            scratch.longs(4)[0] = 99L;
            assertEquals(0L, scratch.longsZeroed(4)[0]);
            scratch.bytes(4)[0] = 7;
            assertEquals(0, scratch.bytesZeroed(4)[0]);
            scratch.ints(4)[0] = 9;
            assertEquals(0, scratch.intsZeroed(4)[0]);
            assertTrue(scratch.retainedBytes() > 0);
        } finally {
            scratch.releaseOversized(256, 1024); // restore near-default for other tests
        }
    }
}
