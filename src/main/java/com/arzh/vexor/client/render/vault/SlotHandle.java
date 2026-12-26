package com.arzh.vexor.client.render.vault;

/**
 * Snapshot reference to one vault slot: which bucket, which of its 64 slots,
 * and the slot generation at the time the handle was issued.
 *
 * <p>The generation increments whenever the slot's payload is replaced or
 * evicted. A handle kept across frames can therefore be checked with
 * {@link SectionVault#isCurrent(SlotHandle)} instead of silently pointing at
 * different data. Handles are values; creating one does not pin anything.
 *
 * @param bucketKey packed bucket coordinates (see {@link VaultBucket})
 * @param slotIndex 0..63 within the bucket
 * @param generation slot generation when issued
 */
public record SlotHandle(long bucketKey, int slotIndex, long generation) {

    public SlotHandle {
        if (slotIndex < 0 || slotIndex >= VaultBucket.SLOT_COUNT) {
            throw new IllegalArgumentException("slotIndex out of range: " + slotIndex);
        }
    }
}
