package com.arzh.chronicx.lanec.visible;

/** Integer section coordinates (16-block section units, caller's convention). */
public record SectionKey(int x, int y, int z) implements Comparable<SectionKey> {
    public long distanceSqTo(double cx, double cy, double cz) {
        double dx = (x + 0.5) - cx, dy = (y + 0.5) - cy, dz = (z + 0.5) - cz;
        return Math.round(dx * dx + dy * dy + dz * dz);
    }
    public SectionKey offset(int dx, int dy, int dz) { return new SectionKey(x + dx, y + dy, z + dz); }
    @Override public int compareTo(SectionKey o) {
        int c = Integer.compare(x, o.x);
        if (c != 0) return c;
        c = Integer.compare(y, o.y);
        return c != 0 ? c : Integer.compare(z, o.z);
    }
}
