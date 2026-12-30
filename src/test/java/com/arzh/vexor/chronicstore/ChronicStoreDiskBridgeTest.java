package com.arzh.vexor.chronicstore;

import com.arzh.vexor.chronicdisk.CacheKey;
import com.arzh.vexor.chronicdisk.ChronicDisk;
import com.arzh.vexor.chronicdisk.ChronicDiskConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ChronicStore <-> ChronicDisk bridge roundtrips: derived bytes are computed
 * once, persisted under their input fingerprint, and reused from disk (even
 * by a fresh store, i.e. a later run) instead of recomputed. A changed
 * fingerprint or a corrupted entry is a miss, never stale data.
 */
@Timeout(30)
class ChronicStoreDiskBridgeTest {

    @TempDir
    Path temp;

    private ChronicDisk disk() throws Exception {
        return new ChronicDisk(ChronicDiskConfig.of(temp.resolve("cache"), 1 << 20));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void registerDerivedComputesOnceThenReusesDiskCopy() throws Exception {
        var store = new ChronicStore();
        var bridge = new ChronicStoreDiskBridge(store, disk());
        var key = CacheKey.of("vexor-test", "derived-blob", "input-v1");
        AtomicInteger computes = new AtomicInteger();

        var first = bridge.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("derived-payload"); });
        assertFalse(first.fromDisk(), "first registration is a disk miss");
        assertEquals(ChronicStore.ReloadOutcome.ADDED, first.registration().outcome());
        assertEquals(1, computes.get());
        assertArrayEquals(bytes("derived-payload"),
                store.copyBytes(first.registration().handle()));

        var second = bridge.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("must-not-be-used"); });
        assertTrue(second.fromDisk(), "same fingerprint reuses the disk copy");
        assertEquals(ChronicStore.ReloadOutcome.KEPT, second.registration().outcome());
        assertEquals(first.registration().handle(), second.registration().handle());
        assertEquals(1, computes.get(), "compute must not run on a disk hit");
        assertArrayEquals(bytes("derived-payload"),
                store.copyBytes(second.registration().handle()));

        // Fresh store over the same disk root = a later run/reload: the
        // persisted copy is loaded and interned without recomputing.
        var restartedStore = new ChronicStore();
        var restarted = new ChronicStoreDiskBridge(restartedStore, disk());
        var third = restarted.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("must-not-be-used"); });
        assertTrue(third.fromDisk());
        assertEquals(ChronicStore.ReloadOutcome.ADDED, third.registration().outcome());
        assertEquals(1, computes.get());
        assertArrayEquals(bytes("derived-payload"),
                restartedStore.copyBytes(third.registration().handle()));
    }

    @Test
    void changedInputFingerprintMissesAndRecomputes() throws Exception {
        var store = new ChronicStore();
        var bridge = new ChronicStoreDiskBridge(store, disk());
        var keyV1 = CacheKey.of("vexor-test", "derived-blob", "input-v1");
        var keyV2 = CacheKey.of("vexor-test", "derived-blob", "input-v2");
        AtomicInteger computes = new AtomicInteger();

        var v1 = bridge.registerDerived("blob", ResourceKind.DATA, keyV1,
                () -> { computes.incrementAndGet(); return bytes("one"); });
        assertFalse(v1.fromDisk());

        var v2 = bridge.registerDerived("blob", ResourceKind.DATA, keyV2,
                () -> { computes.incrementAndGet(); return bytes("two"); });
        assertFalse(v2.fromDisk(), "changed inputs must not reuse stale derived data");
        assertEquals(ChronicStore.ReloadOutcome.REPLACED, v2.registration().outcome());
        assertEquals(2, computes.get());
        assertArrayEquals(bytes("two"), store.copyBytes(v2.registration().handle()));

        // The v1 entry is still on disk: switching back hits it and replaces.
        var back = bridge.registerDerived("blob", ResourceKind.DATA, keyV1,
                () -> { computes.incrementAndGet(); return bytes("must-not-be-used"); });
        assertTrue(back.fromDisk());
        assertEquals(ChronicStore.ReloadOutcome.REPLACED, back.registration().outcome());
        assertEquals(2, computes.get());
        assertArrayEquals(bytes("one"), store.copyBytes(back.registration().handle()));
    }

    @Test
    void persistThenLoadInternedRoundtripsBytesAndDedups() throws Exception {
        var store = new ChronicStore();
        var bridge = new ChronicStoreDiskBridge(store, disk());
        var key = CacheKey.of("vexor-test", "persisted-blob", "input-v1");
        byte[] payload = bytes("persist-me");

        var handle = store.intern(ResourceKind.DATA, payload);
        bridge.persist(handle, key);

        var loaded = bridge.loadInterned(ResourceKind.DATA, key);
        assertTrue(loaded.isPresent());
        assertEquals(handle, loaded.get(), "same kind + bytes dedup to the live blob");
        assertArrayEquals(payload, store.copyBytes(loaded.get()));
        assertEquals(2, store.refCount(handle));

        store.release(loaded.get()); // caller-owned reference from loadInterned
        assertEquals(1, store.refCount(handle));
        assertTrue(store.isLive(handle));

        // Same disk bytes under another kind are a different blob.
        var asModel = bridge.loadInterned(ResourceKind.MODEL, key);
        assertTrue(asModel.isPresent());
        assertNotEquals(handle, asModel.get());
        assertArrayEquals(payload, store.copyBytes(asModel.get()));
        store.release(asModel.get());

        assertTrue(bridge.loadInterned(ResourceKind.DATA,
                CacheKey.of("vexor-test", "never-written", "input-v1")).isEmpty(),
                "unknown key is a miss, not an error");

        store.release(handle);
    }

    @Test
    void corruptedDiskEntryIsMissAndRecomputed() throws Exception {
        var store = new ChronicStore();
        var disk = disk();
        var bridge = new ChronicStoreDiskBridge(store, disk);
        var key = CacheKey.of("vexor-test", "derived-blob", "input-v1");
        AtomicInteger computes = new AtomicInteger();

        bridge.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("derived-payload"); });
        assertEquals(1, computes.get());

        // Flip the last payload byte on disk: checksum validation must
        // reject the entry instead of returning corrupted derived data.
        Path entry;
        try (Stream<Path> walk = Files.walk(temp)) {
            entry = walk.filter(p -> p.getFileName().toString().endsWith(".chrd"))
                    .findFirst().orElseThrow();
        }
        byte[] raw = Files.readAllBytes(entry);
        raw[raw.length - 1] ^= 0xFF;
        Files.write(entry, raw);

        var recovered = bridge.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("derived-payload"); });
        assertFalse(recovered.fromDisk(), "corrupted entry is a miss");
        assertEquals(2, computes.get(), "corruption triggers recompute");
        assertEquals(1, disk.stats().corruptMisses());
        assertArrayEquals(bytes("derived-payload"),
                store.copyBytes(recovered.registration().handle()));

        // The recompute rewrote a clean entry: next registration hits disk.
        var clean = bridge.registerDerived("blob", ResourceKind.DATA, key,
                () -> { computes.incrementAndGet(); return bytes("must-not-be-used"); });
        assertTrue(clean.fromDisk());
        assertEquals(2, computes.get());
    }

    @Test
    void bridgeRejectsNullArguments() throws Exception {
        var store = new ChronicStore();
        var disk = disk();
        assertThrows(NullPointerException.class,
                () -> new ChronicStoreDiskBridge(null, disk));
        assertThrows(NullPointerException.class,
                () -> new ChronicStoreDiskBridge(store, null));
        var bridge = new ChronicStoreDiskBridge(store, disk);
        var key = CacheKey.of("vexor-test", "derived-blob", "input-v1");
        assertThrows(NullPointerException.class,
                () -> bridge.registerDerived("blob", ResourceKind.DATA, null, () -> bytes("x")));
        assertThrows(NullPointerException.class,
                () -> bridge.registerDerived("blob", ResourceKind.DATA, key, null));
    }
}
