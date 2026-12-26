package com.arzh.vexor.client.render.sight;

import com.arzh.vexor.client.render.core.SectionAddress;

/**
 * Six frustum planes extracted from a view-projection matrix, with an
 * axis-aligned box test. Plane extraction follows the published
 * Gribb–Hartmann method (textbook linear algebra): each frustum plane is a
 * sum/difference of matrix rows. Box test uses the positive-vertex method:
 * for each plane, test the box corner farthest along the plane normal; if
 * even that corner is outside, the whole box is outside.
 *
 * <p>Matrix convention: column-major float[16], as produced by OpenGL-style
 * math libraries (element [col*4+row]). Clip space z in [-w, w] (OpenGL).
 * Planes are normalised so distances are in world units.
 */
public final class FrustumPlanes {

    // Plane order: left, right, bottom, top, near, far.
    private final float[] planes = new float[6 * 4];

    private FrustumPlanes() {}

    public static FrustumPlanes fromViewProjection(float[] m) {
        if (m == null || m.length != 16) {
            throw new IllegalArgumentException("matrix must be float[16] column-major");
        }
        FrustumPlanes f = new FrustumPlanes();
        // Rows of the matrix (row r = m[r], m[4+r], m[8+r], m[12+r]).
        f.setPlane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12]);   // left:   w + x
        f.setPlane(1, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12]);   // right:  w - x
        f.setPlane(2, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13]);   // bottom: w + y
        f.setPlane(3, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13]);   // top:    w - y
        f.setPlane(4, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14]);  // near:   w + z
        f.setPlane(5, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14]);  // far:    w - z
        return f;
    }

    private void setPlane(int i, float a, float b, float c, float d) {
        float len = (float) Math.sqrt(a * a + b * b + c * c);
        if (len == 0f) {
            // Degenerate matrix: make the plane pass everything (fail-open).
            a = b = c = 0f; d = 1f; len = 1f;
        }
        planes[i * 4] = a / len;
        planes[i * 4 + 1] = b / len;
        planes[i * 4 + 2] = c / len;
        planes[i * 4 + 3] = d / len;
    }

    /** True if the box intersects or is inside the frustum. */
    public boolean boxVisible(double minX, double minY, double minZ,
                                double maxX, double maxY, double maxZ) {
        for (int i = 0; i < 6; i++) {
            float a = planes[i * 4], b = planes[i * 4 + 1],
                  c = planes[i * 4 + 2], d = planes[i * 4 + 3];
            // Positive vertex: corner farthest along the normal.
            double px = a >= 0 ? maxX : minX;
            double py = b >= 0 ? maxY : minY;
            double pz = c >= 0 ? maxZ : minZ;
            if (a * px + b * py + c * pz + d < 0) {
                return false;
            }
        }
        return true;
    }

    /** True if a section's 16-block box intersects the frustum. */
    public boolean sectionVisible(SectionAddress s) {
        double x = s.originBlockX(), y = s.originBlockY(), z = s.originBlockZ();
        double e = SectionAddress.SECTION_SIZE;
        return boxVisible(x, y, z, x + e, y + e, z + e);
    }
}
