package com.arzh.vexor.client.render.sight;

/**
 * Hard caps for one sight walk, so a frame can bound its culling cost.
 * When a cap is hit the walk stops and reports truncation; the caller
 * decides whether undrawn sections fall back to vanilla (fail-open).
 */
public record SightBudget(int maxVisited, int maxQueued) {

    public SightBudget {
        if (maxVisited <= 0 || maxQueued <= 0) {
            throw new IllegalArgumentException("budget caps must be positive");
        }
    }

    /**
     * Budget covering a sphere of the given section radius. Sphere volume
     * is 4/3*pi*r^3; queue pushes are bounded by 6 per visited section
     * (one per face), so maxQueued = 6 * maxVisited is a safe ceiling.
     * A 25% headroom factor covers the walk visiting box corners outside
     * the sphere before the radius check rejects them.
     */
    public static SightBudget forRadius(int radiusSections) {
        if (radiusSections <= 0) {
            throw new IllegalArgumentException("radius must be positive");
        }
        double sphere = 4.0 / 3.0 * Math.PI * radiusSections * radiusSections * radiusSections;
        int visited = (int) Math.ceil(sphere * 1.25);
        return new SightBudget(visited, visited * PortalMask.FACES);
    }
}
