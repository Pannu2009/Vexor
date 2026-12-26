package com.arzh.vexor.client.render.draw;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.Optional;

/**
 * Ring of CPU staging slots for buffer uploads, fenced so a slot is never
 * rewritten while the GPU might still be reading its previous contents.
 *
 * <p>Slot lifecycle: FREE → FILLING (caller writes bytes) → READY (caller
 * submits; bytes are copied through the bridge and a fence is issued) →
 * IN_FLIGHT → FREE (fence reports done). {@link #acquire()} reaps completed
 * fences first; if every slot is still busy it returns empty and the caller
 * defers the upload to a later frame instead of stalling (fail-open).
 *
 * <p>Defaults: 4 slots. One frame typically has at most a couple of upload
 * batches in flight; four gives two frames of slack on a double-buffered
 * pipeline without pinning excessive staging memory. Both counts are
 * caller-tunable via the constructor.
 *
 * <p>Render-thread only; deliberately unsynchronised.
 */
public final class UploadRing {

    public static final int DEFAULT_SLOT_COUNT = 4;

    public enum SlotState {FREE, FILLING, READY, IN_FLIGHT}

    /** One staging slot. Bytes are written via {@link #staging()}. */
    public final class UploadSlot {
        private final int index;
        private final ByteBuffer staging;
        private SlotState state = SlotState.FREE;
        private int fenceToken;

        private UploadSlot(int index, int capacityBytes) {
            this.index = index;
            this.staging = ByteBuffer.allocateDirect(capacityBytes)
                    .order(ByteOrder.LITTLE_ENDIAN);
        }

        public int index() {
            return index;
        }

        public SlotState state() {
            return state;
        }

        /**
         * Writable staging buffer, positioned at 0 with full capacity.
         * Only valid while FILLING; write bytes, then call
         * {@link UploadRing#submit(UploadSlot, int, int, int)}.
         */
        public ByteBuffer staging() {
            if (state != SlotState.FILLING) {
                throw new IllegalStateException("slot " + index + " is " + state + ", not FILLING");
            }
            return staging;
        }

        public int capacityBytes() {
            return staging.capacity();
        }
    }

    private final GlBridge bridge;
    private final UploadSlot[] slots;
    private int nextSlot;

    public UploadRing(GlBridge bridge, int slotCapacityBytes) {
        this(bridge, DEFAULT_SLOT_COUNT, slotCapacityBytes);
    }

    public UploadRing(GlBridge bridge, int slotCount, int slotCapacityBytes) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        if (slotCount < 1) {
            throw new IllegalArgumentException("slotCount must be >= 1");
        }
        if (slotCapacityBytes < QuadVertexLayout.QUAD_BYTES) {
            throw new IllegalArgumentException(
                    "slot must hold at least one quad (" + QuadVertexLayout.QUAD_BYTES + " bytes)");
        }
        this.slots = new UploadSlot[slotCount];
        for (int i = 0; i < slotCount; i++) {
            slots[i] = new UploadSlot(i, slotCapacityBytes);
        }
    }

    /**
     * Takes the next FREE slot (reaping finished fences first) and marks it
     * FILLING. Empty when all slots are busy — defer, don't stall.
     */
    public Optional<UploadSlot> acquire() {
        reapFinished();
        for (int probe = 0; probe < slots.length; probe++) {
            UploadSlot slot = slots[(nextSlot + probe) % slots.length];
            if (slot.state == SlotState.FREE) {
                slot.state = SlotState.FILLING;
                slot.staging.clear();
                nextSlot = (slot.index + 1) % slots.length;
                return Optional.of(slot);
            }
        }
        return Optional.empty();
    }

    /**
     * Submits the first {@code byteCount} staging bytes to
     * {@code destinationBuffer} at {@code destinationOffset}, issues a
     * fence, and parks the slot IN_FLIGHT until the fence completes.
     */
    public void submit(UploadSlot slot, int destinationBuffer, int destinationOffset, int byteCount) {
        requireOwnSlot(slot);
        if (slot.state != SlotState.FILLING) {
            throw new IllegalStateException("slot " + slot.index + " is " + slot.state + ", not FILLING");
        }
        if (byteCount <= 0 || byteCount > slot.capacityBytes()) {
            throw new IllegalArgumentException(
                    "byteCount " + byteCount + " outside 1.." + slot.capacityBytes());
        }
        slot.state = SlotState.READY;
        try {
            ByteBuffer view = slot.staging.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            view.position(0).limit(byteCount);
            bridge.writeBuffer(destinationBuffer, destinationOffset, view);
            slot.fenceToken = bridge.issueFence();
        } catch (RuntimeException | Error e) {
            slot.fenceToken = 0;
            slot.state = SlotState.FREE;
            throw e;
        }
        slot.state = SlotState.IN_FLIGHT;
    }

    /** Returns a FILLING slot unused (caller changed its mind). */
    public void abandon(UploadSlot slot) {
        requireOwnSlot(slot);
        if (slot.state != SlotState.FILLING) {
            throw new IllegalStateException("only a FILLING slot can be abandoned, slot is " + slot.state);
        }
        slot.state = SlotState.FREE;
    }

    /** Frees every IN_FLIGHT slot whose fence has completed. */
    public int reapFinished() {
        int freed = 0;
        for (UploadSlot slot : slots) {
            if (slot.state == SlotState.IN_FLIGHT && bridge.fenceDone(slot.fenceToken)) {
                bridge.dropFence(slot.fenceToken);
                slot.fenceToken = 0;
                slot.state = SlotState.FREE;
                freed++;
            }
        }
        return freed;
    }

    public int slotCount() {
        return slots.length;
    }

    public int busySlotCount() {
        int busy = 0;
        for (UploadSlot slot : slots) {
            if (slot.state != SlotState.FREE) {
                busy++;
            }
        }
        return busy;
    }

    private void requireOwnSlot(UploadSlot slot) {
        Objects.requireNonNull(slot, "slot");
        if (slot.index < 0 || slot.index >= slots.length || slots[slot.index] != slot) {
            throw new IllegalArgumentException("slot does not belong to this ring");
        }
    }
}
