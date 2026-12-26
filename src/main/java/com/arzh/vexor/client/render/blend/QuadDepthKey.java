package com.arzh.vexor.client.render.blend;

/**
 * Everything the sorter needs to know about one translucent quad: which quad
 * it is, which section it belongs to, and where its centroid sits in
 * model-local coordinates (blocks, relative to the section origin).
 *
 * <p>Coordinate rule: the local centroid is stored and kept local. The
 * section origin is used only inside {@link #depthFrom(CameraPose)} as part
 * of a scalar projection; no vertex coordinate is ever offset here. Applying
 * the origin to geometry is solely the draw module's job.
 *
 * @param quadIndex caller-defined identity of the quad (e.g. its slot in a
 *                  section's quad array); carried through the sort untouched
 * @param sectionX  section address, in sections
 * @param sectionY  section address, in sections
 * @param sectionZ  section address, in sections
 * @param localX    centroid in model-local blocks from the section origin;
 *                  normally within [0, 16] per axis, but oversized models may
 *                  exceed that and are accepted as-is
 * @param localY    centroid, model-local blocks
 * @param localZ    centroid, model-local blocks
 */
public record QuadDepthKey(int quadIndex,
                           int sectionX, int sectionY, int sectionZ,
                           float localX, float localY, float localZ) {

    public QuadDepthKey {
        if (!Float.isFinite(localX) || !Float.isFinite(localY) || !Float.isFinite(localZ)) {
            throw new IllegalArgumentException("local centroid must be finite");
        }
    }

    /**
     * Signed distance of the centroid from the camera along the view axis, in
     * blocks. Larger means farther in front of the camera; negative means
     * behind it. Computed as
     * {@code (sectionOrigin - camera)·forward + local·forward} so the world
     * position of the centroid is never materialised.
     *
     * <p>The pose's forward vector must already be unit length
     * (see {@link CameraPose#normalised()}); {@link DepthKeySorter} ensures
     * this for its callers.
     */
    public float depthFrom(CameraPose pose) {
        double originX = (double) sectionX * CameraPose.SECTION_BLOCKS;
        double originY = (double) sectionY * CameraPose.SECTION_BLOCKS;
        double originZ = (double) sectionZ * CameraPose.SECTION_BLOCKS;
        double sectionPart = (originX - pose.x()) * pose.forwardX()
                + (originY - pose.y()) * pose.forwardY()
                + (originZ - pose.z()) * pose.forwardZ();
        double localPart = localX * pose.forwardX()
                + localY * pose.forwardY()
                + localZ * pose.forwardZ();
        return (float) (sectionPart + localPart);
    }
}
