package com.arzh.vexor.client.render.vault;

import com.arzh.vexor.client.render.core.SectionAddress;

/**
 * Plain main-method tests for the vault (no test framework dependency).
 * Run: java com.arzh.vexor.client.render.vault.VaultTest
 * Exits non-zero on first failure.
 */
public final class VaultTest {

    private static int checks;

    public static void main(String[] args) {
        putGetEvict();
        negativeCoordinates();
        ledgerMatchesAllocations();
        evictionBoundRespected();
        pinnedBucketSurvivesEviction();
        staleHandleDetected();
        replaceUpdatesLedger();
        System.out.println("VaultTest: all " + checks + " checks passed");
    }

    private static MeshPayload payload(int vertexBytes, int indexBytes) {
        return new MeshPayload(new byte[vertexBytes], new byte[indexBytes], vertexBytes / 4);
    }

    private static void putGetEvict() {
        SectionVault vault = new SectionVault(1_000_000);
        SectionAddress at = new SectionAddress(3, 5, -2);
        check(vault.get(at).isEmpty(), "empty vault returns empty");
        MeshPayload data = payload(400, 100);
        vault.put(at, data);
        check(vault.get(at).orElseThrow().byteSize() == 500, "get returns stored payload size");
        check(vault.evict(at), "evict reports removal");
        check(vault.get(at).isEmpty(), "evicted section is gone");
        check(!vault.evict(at), "second evict reports nothing removed");
        check(vault.ledger().payloadBytes() == 0, "ledger back to zero after evict");
        check(vault.bucketCount() == 0, "empty bucket dropped");
    }

    private static void negativeCoordinates() {
        // Bucket addressing must floor, not truncate: section -1 is in
        // bucket -1 (sections -4..-1), section -4 also, section -5 in -2.
        check(VaultBucket.bucketCoord(-1) == -1, "bucketCoord(-1) == -1");
        check(VaultBucket.bucketCoord(-4) == -1, "bucketCoord(-4) == -1");
        check(VaultBucket.bucketCoord(-5) == -2, "bucketCoord(-5) == -2");
        check(VaultBucket.bucketCoord(3) == 0, "bucketCoord(3) == 0");
        check(VaultBucket.bucketCoord(4) == 1, "bucketCoord(4) == 1");

        SectionVault vault = new SectionVault(1_000_000);
        // All 64 sections of the bucket spanning x[-4,0) y[-4,0) z[-4,0)
        // must occupy distinct slots and read back their own payload.
        for (int x = -4; x < 0; x++) {
            for (int y = -4; y < 0; y++) {
                for (int z = -4; z < 0; z++) {
                    vault.put(new SectionAddress(x, y, z), payload(100 + (x + 4) * 16 + (y + 4) * 4 + (z + 4), 0));
                }
            }
        }
        check(vault.bucketCount() == 1, "64 negative sections share one bucket");
        for (int x = -4; x < 0; x++) {
            for (int y = -4; y < 0; y++) {
                for (int z = -4; z < 0; z++) {
                    long expected = 100L + (x + 4) * 16 + (y + 4) * 4 + (z + 4);
                    long actual = vault.get(new SectionAddress(x, y, z)).orElseThrow().byteSize();
                    check(actual == expected, "slot round-trip at " + x + "," + y + "," + z);
                }
            }
        }
        // Neighbouring bucket across the zero boundary is distinct.
        vault.put(new SectionAddress(0, 0, 0), payload(777, 0));
        check(vault.bucketCount() == 2, "section 0,0,0 is a different bucket");
        check(vault.get(new SectionAddress(-1, -1, -1)).orElseThrow().byteSize() == 100 + 48 + 12 + 3,
                "negative bucket untouched by positive put");
    }

    private static void ledgerMatchesAllocations() {
        SectionVault vault = new SectionVault(10_000_000);
        long expectedBytes = 0;
        int expectedCount = 0;
        for (int i = 0; i < 200; i++) {
            int v = 64 + i * 3;
            int idx = i % 50;
            vault.put(new SectionAddress(i, i % 7, -i), payload(v, idx));
            expectedBytes += v + idx;
            expectedCount++;
        }
        MemoryLedger.Snapshot snap = vault.ledger().snapshot();
        check(snap.payloadBytes() == expectedBytes,
                "ledger bytes " + snap.payloadBytes() + " == allocated " + expectedBytes);
        check(snap.payloadCount() == expectedCount, "ledger count matches puts");
        check(snap.bucketCount() == vault.bucketCount(), "ledger bucket count matches vault");
    }

    private static void evictionBoundRespected() {
        long budget = 10_000;
        SectionVault vault = new SectionVault(budget);
        // Each section in its own bucket (x steps of 4), 1,000 bytes each.
        // After many puts the vault must be at or under budget, and the most
        // recently written section must still be present.
        SectionAddress last = null;
        for (int i = 0; i < 100; i++) {
            last = new SectionAddress(i * 4, 0, 0);
            vault.put(last, payload(1_000, 0));
            check(vault.ledger().payloadBytes() <= budget,
                    "under budget after put " + i + ": " + vault.ledger().payloadBytes());
        }
        check(vault.get(last).isPresent(), "newest section survives eviction");
        check(vault.get(new SectionAddress(0, 0, 0)).isEmpty(), "oldest section evicted");
        check(vault.ledger().snapshot().evictedBuckets() > 0, "evictions recorded");
    }

    private static void pinnedBucketSurvivesEviction() {
        SectionVault vault = new SectionVault(2_000);
        SectionAddress pinnedAt = new SectionAddress(0, 0, 0);
        vault.put(pinnedAt, payload(1_500, 0));
        check(vault.pin(pinnedAt), "pin existing bucket");
        // Force over-budget puts in other buckets; pinned bucket must stay,
        // even though it is least-recently-touched.
        for (int i = 1; i <= 5; i++) {
            vault.put(new SectionAddress(i * 4, 0, 0), payload(1_500, 0));
        }
        check(vault.get(pinnedAt).isPresent(), "pinned bucket not evicted");
        vault.unpin(pinnedAt);
        vault.put(new SectionAddress(100, 0, 0), payload(1_500, 0));
        check(vault.get(pinnedAt).isEmpty(), "unpinned bucket evictable again");
    }

    private static void staleHandleDetected() {
        SectionVault vault = new SectionVault(1_000_000);
        SectionAddress at = new SectionAddress(8, 2, 8);
        SlotHandle first = vault.put(at, payload(100, 0));
        check(vault.isCurrent(first), "fresh handle is current");
        vault.put(at, payload(200, 0));
        check(!vault.isCurrent(first), "handle stale after replace");
        SlotHandle second = vault.put(at, payload(300, 0));
        vault.evict(at);
        check(!vault.isCurrent(second), "handle stale after evict");
    }

    private static void replaceUpdatesLedger() {
        SectionVault vault = new SectionVault(1_000_000);
        SectionAddress at = new SectionAddress(1, 1, 1);
        vault.put(at, payload(500, 100));
        vault.put(at, payload(200, 50));
        check(vault.ledger().payloadBytes() == 250, "ledger reflects replacement size");
        check(vault.ledger().payloadCount() == 1, "replace does not double-count");
        vault.clear();
        check(vault.ledger().payloadBytes() == 0, "clear zeroes ledger bytes");
        check(vault.ledger().payloadCount() == 0, "clear zeroes ledger count");
        check(vault.bucketCount() == 0, "clear drops buckets");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
