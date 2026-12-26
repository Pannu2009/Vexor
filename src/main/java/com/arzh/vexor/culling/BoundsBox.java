package com.arzh.vexor.culling;

/** Own axis-aligned bounding box value. Standard geometry term. */
public record BoundsBox(double minX, double minY, double minZ,
                        double maxX, double maxY, double maxZ) {
    public BoundsBox {
        if (!(minX <= maxX && minY <= maxY && minZ <= maxZ))
            throw new IllegalArgumentException("inverted bounds");
    }
    public double centreX() { return (minX + maxX) * 0.5; }
    public double centreY() { return (minY + maxY) * 0.5; }
    public double centreZ() { return (minZ + maxZ) * 0.5; }
    /** Bounding-box diagonal length; drives size-scaled distance caps. */
    public double diagonal() {
        double dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
    public double distanceSquaredTo(double x, double y, double z) {
        double dx = Math.max(0, Math.max(minX - x, x - maxX));
        double dy = Math.max(0, Math.max(minY - y, y - maxY));
        double dz = Math.max(0, Math.max(minZ - z, z - maxZ));
        return dx * dx + dy * dy + dz * dz;
    }
}
