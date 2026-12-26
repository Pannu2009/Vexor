package com.arzh.vexor.client.render.host.snapshot;

import com.arzh.vexor.client.render.bake.SectionRef;
import com.arzh.vexor.client.render.bake.SectionSnapshot;
import com.arzh.vexor.client.render.core.SectionAddress;

import java.util.Objects;

/**
 * Adapter from the rich host snapshot ({@link SectionData}) down to the
 * minimal view the bake module meshes against ({@link SectionSnapshot}).
 *
 * <p>Bake only ever asked for opaque state ids and a cancellation flag;
 * meshers that need kind, light, tint or the border ring should take the
 * {@link SectionData} directly (see {@link #data()}). This bridge exists so
 * existing bake-queue code keeps working unchanged while richer meshers are
 * written against {@code SectionData}.
 *
 * <p>{@link #blockStateId(int, int, int)} accepts the full snapshot range
 * {@code -1..16} per axis, a superset of the {@code 0..15} interior bake
 * documents; outside that range it throws, matching {@link SectionData}.
 */
public final class SnapshotBridge implements SectionSnapshot {

    private final SectionData data;
    private final SectionRef section;

    public SnapshotBridge(SectionData data) {
        this.data = Objects.requireNonNull(data, "data");
        SectionAddress address = data.address();
        this.section = new SectionRef(address.sx(), address.sy(), address.sz());
    }

    public static SnapshotBridge wrap(SectionData data) {
        return new SnapshotBridge(data);
    }

    /** The wrapped snapshot, for meshers that need more than state ids. */
    public SectionData data() {
        return data;
    }

    @Override
    public SectionRef section() {
        return section;
    }

    @Override
    public int blockStateId(int localX, int localY, int localZ) {
        return data.cell(localX, localY, localZ).stateId();
    }

    @Override
    public boolean cancellationRequested() {
        return data.cancelled();
    }
}
