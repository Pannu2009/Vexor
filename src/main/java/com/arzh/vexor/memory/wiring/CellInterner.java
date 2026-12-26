package com.arzh.vexor.memory.wiring;

import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.memory.InternPool;
import com.arzh.vexor.memory.StateKeyPacker;

import java.util.Objects;

/**
 * Interns {@link CellView} snapshot cells so identical cells (air, stone,
 * uniform light/tint) share one instance across section snapshots.
 *
 * <p>Safe hook: VEXOR's own snapshot builder (the platform ChunkSnapshotter
 * adapter) as it freezes each cell. That is VEXOR API, not a vanilla hook:
 * vanilla block states are already canonical in the registry and are never
 * touched here; only the frozen VEXOR copy is deduplicated.
 *
 * <p>Key: the small-domain fields are packed with {@link StateKeyPacker}
 * (kind, fluid eighths 0..8, block light 0..15, sky light 0..15, fullCube);
 * stateId and tintArgb are full-width ints and ride in the key record
 * beside the packed long. Packing rejects out-of-domain values instead of
 * truncating, so distinct cells can never collide into one key.
 *
 * <p>Lifecycle: stateId meaning is adapter/registry-defined, so this pool
 * MUST be cleared on resource/datapack reload and on world unload (the
 * facade does both). InternPool never evicts, so a stale entry would
 * otherwise hand out a cell whose stateId now means something else.
 *
 * <p>Threading/fail-open: same contract as {@link PaintInterner} —
 * synchronized wrapper around the non-thread-safe pool; any failure or a
 * closed gate returns the caller's own cell.
 */
public final class CellInterner {

    /**
     * Cap rationale: one section snapshot with border is 18^3 = 5832 cells;
     * distinct cell values in flight are far fewer than cells. 16384 bounds
     * the pool while covering several sections' worth of distinct values;
     * refusals past the cap are fail-open.
     */
    public static final int DEFAULT_CAPACITY = 16384;

    /** Full key: packed small fields + the two full-width ints. */
    public record CellKey(long packedSmallFields, int stateId, int tintArgb) { }

    private final MemoryGate gate;
    private final InternPool<CellKey, CellView> pool;
    private final StateKeyPacker packer = new StateKeyPacker(
            CellKind.values().length, 9, 16, 16, 2);

    public CellInterner(MemoryGate gate) {
        this(gate, DEFAULT_CAPACITY);
    }

    public CellInterner(MemoryGate gate, int capacity) {
        this.gate = Objects.requireNonNull(gate, "gate");
        this.pool = new InternPool<>(capacity);
    }

    /** Packed small-field key for a cell; exposed for tests/diagnostics. */
    public long packSmallFields(CellView cell) {
        return packer.packFields(
                cell.kind().ordinal(),
                cell.fluidHeightEighths(),
                cell.blockLight(),
                cell.skyLight(),
                cell.fullCube() ? 1 : 0);
    }

    public CellView intern(CellView cell) {
        Objects.requireNonNull(cell, "cell");
        if (!gate.active(MemoryGate.Pool.CELL)) {
            return cell;
        }
        try {
            CellKey key = new CellKey(packSmallFields(cell), cell.stateId(), cell.tintArgb());
            synchronized (this) {
                return pool.intern(key, () -> cell);
            }
        } catch (Throwable t) {
            gate.recordFailure(MemoryGate.Pool.CELL, t);
            return cell;
        }
    }

    public synchronized int size() { return pool.size(); }
    public synchronized long hits() { return pool.hits(); }
    public synchronized long misses() { return pool.misses(); }
    public synchronized long refusals() { return pool.refusals(); }
    public int keyBits() { return packer.totalBits(); }

    /** Required on reload / world unload: stateId meaning may change. */
    public synchronized void clear() { pool.clear(); }
}
