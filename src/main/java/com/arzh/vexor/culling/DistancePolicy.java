package com.arzh.vexor.culling;

/**
 * Distance limits derived from render distance: a section is 16 blocks
 * (Minecraft constant), so the entity render limit is
 * {@code renderDistanceSections * 16} blocks. Tick skipping by distance
 * changes gameplay, so it is opt-in, default off (limit -1 = disabled),
 * and when opted in must exceed the render limit.
 */
public record DistancePolicy(double renderLimitBlocks, double tickLimitBlocks) {

    public static final int SECTION_BLOCKS = 16;

    public DistancePolicy {
        if (!(renderLimitBlocks > 0)) {
            throw new IllegalArgumentException("render limit must be positive");
        }
        if (tickLimitBlocks != -1 && tickLimitBlocks <= renderLimitBlocks) {
            throw new IllegalArgumentException(
                    "opt-in tick limit must exceed render limit, or be -1 (disabled)");
        }
    }

    public static DistancePolicy fromRenderDistance(int renderDistanceSections) {
        if (renderDistanceSections <= 0) {
            throw new IllegalArgumentException("render distance must be positive");
        }
        return new DistancePolicy(renderDistanceSections * (double) SECTION_BLOCKS, -1);
    }

    public DistancePolicy withOptInTickLimit(double tickLimit) {
        return new DistancePolicy(renderLimitBlocks, tickLimit);
    }

    public boolean tickSkippingOptedIn() {
        return tickLimitBlocks != -1;
    }
}
