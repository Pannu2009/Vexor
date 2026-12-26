package com.arzh.vexor.feature.culling;

/** Pure distance-culling decision with hysteresis. Render-only. */
public final class DistanceLogic {
    /** Reappear at 92% of the hide distance so borderline mobs do not flicker. */
    public static final double HYSTERESIS_FACTOR = 0.92;

    private DistanceLogic() {}

    /**
     * @param currentlyHidden previous decision for this object
     * @param distanceSq squared distance from camera
     * @param limitBlocks configured draw distance; &lt;= 0 disables culling
     * @return new hidden decision
     */
    public static boolean hidden(boolean currentlyHidden, double distanceSq, double limitBlocks) {
        if (limitBlocks <= 0 || !Double.isFinite(distanceSq) || distanceSq < 0) return false;
        double showAt = limitBlocks * (currentlyHidden ? HYSTERESIS_FACTOR : 1.0);
        return distanceSq > showAt * showAt;
    }

    /** Back-face test for flat wall decorations (paintings, item frames). */
    public static boolean facingAway(double camX, double camY, double camZ,
                                     double posX, double posY, double posZ,
                                     double normalX, double normalY, double normalZ) {
        double dot = (camX - posX) * normalX + (camY - posY) * normalY + (camZ - posZ) * normalZ;
        // Strictly behind the plane only; edge-on (dot == 0) still renders.
        return dot < 0.0;
    }
}
