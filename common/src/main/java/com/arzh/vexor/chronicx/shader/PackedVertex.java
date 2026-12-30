package com.arzh.vexor.chronicx.shader;

/**
 * Plain value form of one terrain vertex, before packing / after unpacking.
 *
 * @param x          chunk-local position
 * @param y          chunk-local position
 * @param z          chunk-local position
 * @param red        0..255
 * @param green      0..255
 * @param blue       0..255
 * @param alpha      0..255
 * @param u          atlas coordinate, clamped to [0,1] when packed
 * @param v          atlas coordinate, clamped to [0,1] when packed
 * @param blockLight 0..15, clamped when packed
 * @param skyLight   0..15, clamped when packed
 */
public record PackedVertex(
        float x, float y, float z,
        int red, int green, int blue, int alpha,
        float u, float v,
        int blockLight, int skyLight) {
}
