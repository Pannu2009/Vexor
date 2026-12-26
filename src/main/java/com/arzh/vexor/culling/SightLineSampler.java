package com.arzh.vexor.culling;

/**
 * Caller-supplied occlusion query: true if the segment from camera to the
 * target box is blocked by opaque geometry. Platform implements raycast;
 * core logic stays pure and testable with fakes.
 */
@FunctionalInterface
public interface SightLineSampler {
    boolean blocked(double camX, double camY, double camZ, BoundsBox target);
}
