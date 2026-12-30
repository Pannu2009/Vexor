package com.arzh.vexor.chronicx.host;

import com.arzh.vexor.chronicx.host.core.MeshRequestQueue;
import com.arzh.vexor.chronicx.host.core.SectionKey;
import com.arzh.vexor.chronicx.visibility.Aabb;
import com.arzh.vexor.chronicx.visibility.Frustum;
import com.arzh.vexor.chronicx.visibility.Plane;
import com.arzh.vexor.chronicx.visibility.SectionPos;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Computes the visible section set fed into {@link HostRuntime}:
 * every section inside render distance around the camera, frustum-culled
 * when a frustum is supplied, nearest/in-front first.
 *
 * <p>Culling is real, not a cap: a section is kept only when its box
 * (grown by one section, so camera rotation between refreshes and model
 * overflow cannot pop geometry) intersects the frustum and its closest
 * point is within {@code (renderDistance + 2)} chunks of the camera.
 * The result is the full visible set and coverage is measured against
 * all of it; callers must not truncate it, or suppression would engage
 * while unmeshed sections outside the truncated prefix are on screen.
 * It still over-includes occluded sections (no occlusion graph yet), so
 * coverage stays a conservative lower bound, never an overclaim.
 *
 * <p>Recompute only when the camera section, render distance, or level
 * height range changes (the host glue does that); a full scan at render
 * distance 32 touches ~100k candidate sections.
 *
 * <p>Author: ChronicX host wiring lane A, 2026-12-28. Own code.
 */
public final class VisibleSetFeed {

    /** Camera + range inputs for one feed computation. */
    public record CameraView(double x, double y, double z,
                             double lookX, double lookY, double lookZ,
                             int renderDistanceChunks,
                             int minSectionY, int maxSectionYExclusive) {
        public CameraView {
            if (renderDistanceChunks < 0) {
                throw new IllegalArgumentException(
                        "renderDistanceChunks < 0: " + renderDistanceChunks);
            }
            if (maxSectionYExclusive < minSectionY) {
                throw new IllegalArgumentException("empty section Y range: "
                        + minSectionY + ".." + maxSectionYExclusive);
            }
        }

        public SectionKey cameraSection() {
            return HostSectionKeys.ofPoint(x, y, z);
        }
    }

    private VisibleSetFeed() {
    }

    /**
     * Visible sections, nearest/in-front first.
     *
     * @param frustum     world-space frustum, or null for box-only
     * @param maxSections hard cap after sorting; {@code <= 0} means no cap
     */
    public static List<SectionKey> compute(CameraView view, Frustum frustum, int maxSections) {
        Objects.requireNonNull(view, "view");
        SectionKey centre = view.cameraSection();
        int radius = view.renderDistanceChunks();
        double maxDist = (radius + 2.0) * SectionKey.SIZE;
        double maxDistSq = maxDist * maxDist;
        record Scored(SectionKey key, double priority) {
        }
        List<Scored> scored = new ArrayList<>();
        for (int sx = centre.x() - radius; sx <= centre.x() + radius; sx++) {
            for (int sz = centre.z() - radius; sz <= centre.z() + radius; sz++) {
                for (int sy = view.minSectionY(); sy < view.maxSectionYExclusive(); sy++) {
                    Aabb box = Aabb.ofSection(new SectionPos(sx, sy, sz), SectionKey.SIZE);
                    if (box.distanceSquaredTo(view.x(), view.y(), view.z()) > maxDistSq) {
                        continue;
                    }
                    if (frustum != null && !frustum.isVisible(box.expanded(SectionKey.SIZE))) {
                        continue;
                    }
                    SectionKey key = new SectionKey(sx, sy, sz);
                    scored.add(new Scored(key, MeshRequestQueue.priorityFor(
                            key, view.x(), view.y(), view.z(),
                            view.lookX(), view.lookY(), view.lookZ())));
                }
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::priority));
        int limit = maxSections > 0 ? Math.min(maxSections, scored.size()) : scored.size();
        List<SectionKey> out = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            out.add(scored.get(i).key());
        }
        return List.copyOf(out);
    }

    /** Compute and feed into the runtime; returns visible coverage 0..1. */
    public static double feedInto(HostRuntime runtime, CameraView view,
                                  Frustum frustum, int maxSections) {
        Objects.requireNonNull(runtime, "runtime");
        List<SectionKey> visible = compute(view, frustum, maxSections);
        return runtime.setVisibleSections(visible,
                view.x(), view.y(), view.z(),
                view.lookX(), view.lookY(), view.lookZ());
    }

    /**
     * World-space frustum from a world-space view-projection matrix
     * (projection * view with camera translation included).
     */
    public static Frustum frustumFromViewProjection(Matrix4f viewProjection) {
        Objects.requireNonNull(viewProjection, "viewProjection");
        float[] elements = viewProjection.get(new float[16]);
        double[] matrix = new double[16];
        for (int i = 0; i < 16; i++) {
            matrix[i] = elements[i];
        }
        return Frustum.fromViewProjection(matrix);
    }

    /**
     * World-space frustum from a camera-relative view-projection matrix
     * (the usual render form: no world camera translation). Each plane
     * {@code a·q + d >= 0} over camera-relative points {@code q = p - cam}
     * becomes {@code a·p + (d - a·cam) >= 0} over world points.
     */
    public static Frustum frustumFromCameraRelativeViewProjection(
            Matrix4f viewProjection, double camX, double camY, double camZ) {
        Frustum relative = frustumFromViewProjection(viewProjection);
        Plane[] planes = new Plane[6];
        for (int i = 0; i < 6; i++) {
            Plane plane = relative.plane(i);
            double d = plane.d() - (plane.a() * camX + plane.b() * camY + plane.c() * camZ);
            planes[i] = Plane.of(plane.a(), plane.b(), plane.c(), d);
        }
        return Frustum.ofPlanes(planes[0], planes[1], planes[2],
                planes[3], planes[4], planes[5]);
    }
}
