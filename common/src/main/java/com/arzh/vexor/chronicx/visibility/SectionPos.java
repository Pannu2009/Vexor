package com.arzh.vexor.chronicx.visibility;

/** Integer coordinates of one cubic section in the section grid. */
public record SectionPos(int x, int y, int z) {

    public SectionPos offset(Direction direction) {
        return new SectionPos(x + direction.dx(), y + direction.dy(), z + direction.dz());
    }

    public SectionPos offset(int dx, int dy, int dz) {
        return new SectionPos(x + dx, y + dy, z + dz);
    }

    /** Chebyshev (king-move) distance: max of the per-axis absolute deltas. */
    public int chebyshevDistanceTo(SectionPos other) {
        int dx = Math.abs(x - other.x);
        int dy = Math.abs(y - other.y);
        int dz = Math.abs(z - other.z);
        return Math.max(dx, Math.max(dy, dz));
    }

    public int manhattanDistanceTo(SectionPos other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
    }
}
