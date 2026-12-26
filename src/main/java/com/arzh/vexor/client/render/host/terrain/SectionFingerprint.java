package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;

import java.util.Objects;

/**
 * Content hash of a section snapshot, for event-free dirty detection.
 *
 * <p>Why this exists: there is no verified NeoForge client event in this
 * tree that reports "a block changed in this section" (see README,
 * invalidation section). Without mixins, the honest fallback is to
 * re-snapshot resident sections on a budgeted round-robin and compare
 * fingerprints. The border ring is included, so a neighbour change that
 * alters this section's border faces or light also flips the hash.
 *
 * <p>Every field the mesher reads is hashed: kind, stateId, fluid
 * height, block/sky light, tint, fullCube. A light-only or tint-only
 * change therefore re-bakes too — correct, if occasionally eager.
 *
 * <p>Cost honesty: fingerprinting needs a fresh snapshot (18^3 cells on
 * the render thread), the same cost as baking the section. Polling is
 * therefore budgeted per frame and only covers resident sections;
 * detection latency is roughly {@code resident / dirtyPollPerFrame}
 * frames. It is a safety net under a future event/mixin signal, not a
 * replacement for one.
 */
public final class SectionFingerprint {

    private SectionFingerprint() {
    }

    /** FNV-1a style mix over every cell in the snapshot volume. */
    public static long of(SectionData data) {
        Objects.requireNonNull(data, "data");
        long hash = 0xcbf29ce484222325L;
        for (int y = SectionData.MIN; y <= SectionData.MAX; y++) {
            for (int z = SectionData.MIN; z <= SectionData.MAX; z++) {
                for (int x = SectionData.MIN; x <= SectionData.MAX; x++) {
                    CellView cell = data.cell(x, y, z);
                    hash = mix(hash, cell.kind().ordinal());
                    hash = mix(hash, cell.stateId());
                    hash = mix(hash, cell.fluidHeightEighths());
                    hash = mix(hash, cell.blockLight());
                    hash = mix(hash, cell.skyLight());
                    hash = mix(hash, cell.tintArgb());
                    hash = mix(hash, cell.fullCube() ? 1 : 0);
                }
            }
        }
        // Never return 0: 0 is the coordinator's "no fingerprint" value.
        return hash == 0L ? 1L : hash;
    }

    private static long mix(long hash, int value) {
        hash ^= value & 0xFFFF_FFFFL;
        hash *= 0x100000001b3L;
        hash ^= hash >>> 29;
        return hash;
    }
}
