package com.arzh.vexor.chronicx.sink;
/** Section coordinates (16-block units). Origin = key * 16. Own code, Lane B. */
public record SectionKey(int x, int y, int z) {
    public double originX() { return x * 16.0; }
    public double originY() { return y * 16.0; }
    public double originZ() { return z * 16.0; }
    /** Squared distance from camera to section centre; sort key only. */
    public double distanceSqToCentre(double cx, double cy, double cz) {
        double dx = originX() + 8.0 - cx, dy = originY() + 8.0 - cy, dz = originZ() + 8.0 - cz;
        return dx*dx + dy*dy + dz*dz;
    }
}
