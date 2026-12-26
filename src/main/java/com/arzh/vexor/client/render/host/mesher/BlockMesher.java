package com.arzh.vexor.client.render.host.mesher;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.host.snapshot.CellKind;
import com.arzh.vexor.client.render.host.snapshot.CellView;
import com.arzh.vexor.client.render.host.snapshot.SectionData;
import com.arzh.vexor.client.render.model.SurfacePaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Turns one section snapshot into painted block faces.
 *
 * <p>Scope: full-cube block faces only. Air emits nothing. Fluid surfaces
 * are another lane's job — fluid cells emit nothing here, but solid faces
 * next to fluid DO emit (fluid does not occlude them). Non-full-cube
 * blocks (slabs, plants, panes, ...) emit no cube faces here either;
 * their real model geometry comes through the model adapter, and this
 * mesher must not invent a cube around them.
 *
 * <p>Face culling, per face of a non-air full-cube cell, looking at the
 * neighbouring cell across that face:
 * <ul>
 *   <li>Neighbour is {@code FULL_OPAQUE} and a full cube: the face is
 *       fully hidden — culled.</li>
 *   <li>Both cells are {@code TRANSLUCENT} with the same {@code stateId}
 *       and the neighbour is a full cube: internal face between two
 *       blocks of the same translucent material (glass against glass) —
 *       culled, so a glass wall shows no internal seams. Translucent
 *       neighbours of a DIFFERENT state keep both faces; cutout
 *       neighbours (leaves against leaves) also keep both faces, since
 *       cutout holes can reveal what is behind them.</li>
 *   <li>Everything else emits: neighbour air, cutout, translucent,
 *       fluid, or anything that is not a full cube (a slab only covers
 *       half the face, so the face behind it is still partly visible).</li>
 * </ul>
 *
 * <p>Those rules are not re-implemented here: each face goes through
 * {@link FaceCullWiring} (snapshot cell -&gt; cover adapter -&gt; face
 * judge -&gt; coordinator arbitration), which owns the gate and the
 * counters. Gate off draws every face, internal ones included. Every
 * doubt draws: unknown or partial neighbour cover, a neighbour lookup
 * that throws or returns null (that face then takes air light, since
 * the neighbour's light is unknown too), or a failure inside the
 * culling path itself. The one verdict change from the old inline rule:
 * two translucent cells both claiming {@code stateId} 0 no longer cull
 * their shared face — 0 means "no material identity claimed", so the
 * face draws.
 *
 * <p>Per emitted face:
 * <ul>
 *   <li>Positions are section-local ({@code 0..16}). The section origin
 *       is never read and never added — see {@link PaintedQuad}. Border
 *       neighbours are read at coordinates {@code -1} and {@code 16},
 *       which the snapshot contract provides.</li>
 *   <li>UVs cover the full {@code 0..1} face. Mapping that unit square
 *       into a texture atlas (which sprite, which rotation) is the
 *       adapter's job; the mesher does not know the atlas. On side
 *       faces u runs left-to-right and v bottom-to-top as seen from
 *       outside the face; on the top/bottom faces u runs along +X and
 *       v along +Z.</li>
 *   <li>Light comes from the NEIGHBOUR cell across the face (the cell
 *       the face is exposed to), packed {@code block | (sky << 8)} on
 *       all four corners — flat face lighting, no per-corner smoothing.
 *       Levels outside {@code 0..15} are clamped rather than failing the
 *       whole section over a cosmetic value.</li>
 *   <li>Colour is the cell's {@code tintArgb} on all four corners,
 *       applied as-is. An untinted block must arrive with
 *       {@code 0xFFFFFFFF}; a tint of {@code 0} would render invisible
 *       and is the snapshot adapter's bug to fix, not masked here.</li>
 *   <li>Paint kind maps from the cell kind
 *       ({@code FULL_OPAQUE->OPAQUE}, {@code CUTOUT->CUTOUT},
 *       {@code TRANSLUCENT->TRANSLUCENT}), directional shading, tint
 *       slot {@link SurfacePaint#NO_TINT} (tint is already baked into
 *       the corner colours), alpha cutoff 0 — an adapter that knows a
 *       cutout threshold can raise it on its own copy of the paint.</li>
 * </ul>
 *
 * <p>Cancellation: {@code cancelled()} is polled once before each
 * y-layer (plus once at the end). If it reports true, meshing stops and
 * a partial {@link MeshResult} with {@code cancelled=true} is returned —
 * no exception. The caller is expected to discard partial results.
 *
 * <p>Output order is deterministic: y layer, then z row, then x, faces
 * {@code 0..5} per cell. Sorting translucent quads for blending is the
 * blend lane's job, not done here.
 *
 * <p>Thread-safe: one instance may mesh many sections concurrently, as
 * long as each {@link SectionData} is safe to read from the thread
 * meshing it. The only shared mutable state is the wiring's atomic
 * gate/counters.
 */
public final class BlockMesher {

    /** Face step per direction 0..5 (-X, +X, -Y, +Y, -Z, +Z). */
    private static final int[] STEP_X = {-1, 1, 0, 0, 0, 0};
    private static final int[] STEP_Y = {0, 0, -1, 1, 0, 0};
    private static final int[] STEP_Z = {0, 0, 0, 0, -1, 1};

    /**
     * Corner offsets within the unit cube, per face, corners in winding
     * order counter-clockwise seen from outside the face.
     * {@code CORNERS[face][corner]} is {@code {dx, dy, dz}}, each 0 or 1.
     */
    private static final int[][][] CORNERS = {
            // 0 = -X plane, viewed from -X: left is -Z, right is +Z.
            {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}},
            // 1 = +X plane, viewed from +X: left is +Z, right is -Z.
            {{1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}},
            // 2 = -Y plane (bottom): u along +X, v along +Z.
            {{0, 0, 1}, {0, 0, 0}, {1, 0, 0}, {1, 0, 1}},
            // 3 = +Y plane (top): u along +X, v along +Z.
            {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
            // 4 = -Z plane, viewed from -Z: left is +X, right is -X.
            {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}},
            // 5 = +Z plane, viewed from +Z: left is -X, right is +X.
            {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}},
    };

    /** Full-face UVs per face/corner, matching {@link #CORNERS} order. */
    private static final float[][][] FACE_UVS = {
            {{0, 0}, {1, 0}, {1, 1}, {0, 1}}, // -X
            {{0, 0}, {1, 0}, {1, 1}, {0, 1}}, // +X
            {{0, 1}, {0, 0}, {1, 0}, {1, 1}}, // -Y: corner (x,z+1) is u=0,v=1
            {{0, 0}, {0, 1}, {1, 1}, {1, 0}}, // +Y
            {{0, 0}, {1, 0}, {1, 1}, {0, 1}}, // -Z
            {{0, 0}, {1, 0}, {1, 1}, {0, 1}}, // +Z
    };

    // Paints are immutable values; share one instance per kind.
    private static final SurfacePaint PAINT_OPAQUE = SurfacePaint.of(SurfaceKind.OPAQUE);
    private static final SurfacePaint PAINT_CUTOUT = SurfacePaint.of(SurfaceKind.CUTOUT);
    private static final SurfacePaint PAINT_TRANSLUCENT =
            SurfacePaint.of(SurfaceKind.TRANSLUCENT);

    private final FaceCullWiring faceCull;

    /** Mesher with private, enabled face culling (previous behaviour). */
    public BlockMesher() {
        this(FaceCullWiring.meshOnly());
    }

    /**
     * Mesher sharing the host's face-culling wiring, so one gate and one
     * set of counters govern every mesher (and any other coordinator
     * call site the host drives through the same instance).
     */
    public BlockMesher(FaceCullWiring faceCull) {
        this.faceCull = Objects.requireNonNull(faceCull, "faceCull");
    }

    /** The wiring deciding this mesher's faces: gate, counters, stats. */
    public FaceCullWiring faceCullWiring() {
        return faceCull;
    }

    /**
     * Meshes one section. Returns the quads plus per-kind counts and the
     * cancellation flag; see the class docs for the exact rules.
     *
     * @throws NullPointerException if {@code data} is null
     * @throws IllegalStateException if the snapshot returns a null
     *         interior cell (neighbour lookups fail open instead: the
     *         face draws with air light)
     */
    public MeshResult mesh(SectionData data) {
        Objects.requireNonNull(data, "data");
        List<PaintedQuad> quads = new ArrayList<>(1024);
        int opaque = 0;
        int cutout = 0;
        int translucent = 0;
        boolean cancelled = false;

        for (int y = 0; y < SectionData.SIZE && !cancelled; y++) {
            if (data.cancelled()) {
                cancelled = true;
                break;
            }
            for (int z = 0; z < SectionData.SIZE; z++) {
                for (int x = 0; x < SectionData.SIZE; x++) {
                    CellView cell = requireCell(data, x, y, z);
                    if (!emitsCubeFaces(cell)) {
                        continue;
                    }
                    for (int face = 0; face < 6; face++) {
                        CellView neighbour = neighbourOrNull(data,
                                x + STEP_X[face], y + STEP_Y[face], z + STEP_Z[face]);
                        if (!faceCull.drawFace(cell, neighbour)) {
                            continue;
                        }
                        // Null neighbour = lookup failed and the face
                        // drew fail-open; its light is unknown, use air.
                        quads.add(buildFace(x, y, z, face, cell,
                                neighbour != null ? neighbour : CellView.air()));
                        switch (cell.kind()) {
                            case FULL_OPAQUE -> opaque++;
                            case CUTOUT -> cutout++;
                            case TRANSLUCENT -> translucent++;
                            default -> throw new IllegalStateException(
                                    "unreachable: " + cell.kind() + " emits no cube faces");
                        }
                    }
                }
            }
        }
        if (!cancelled && data.cancelled()) {
            // Cancelled during the last layer: the mesh may be complete,
            // but flag it anyway so the caller re-meshes rather than
            // trusting a section whose snapshot was being torn down.
            cancelled = true;
        }
        return new MeshResult(quads, opaque, cutout, translucent, cancelled);
    }

    /** Only non-air, non-fluid full cubes get cube faces from this mesher. */
    private static boolean emitsCubeFaces(CellView cell) {
        return cell.fullCube()
                && cell.kind() != CellKind.AIR
                && cell.kind() != CellKind.FLUID;
    }

    /**
     * Neighbour cell, or {@code null} when the snapshot cannot produce
     * one (throws, or returns null). Null is the fail-open signal the
     * wiring turns into an UNKNOWN cover: the face draws. Interior
     * cells stay strict via {@link #requireCell} — a cell that cannot
     * be read cannot be meshed at all, but a neighbour that cannot be
     * read only means "cover unknown".
     */
    private static CellView neighbourOrNull(SectionData data, int x, int y, int z) {
        try {
            return data.cell(x, y, z);
        } catch (RuntimeException lookupFailure) {
            return null;
        }
    }

    private static PaintedQuad buildFace(int x, int y, int z, int face,
                                         CellView cell, CellView neighbour) {
        float[] positions = new float[12];
        float[] uvs = new float[8];
        int[][] corners = CORNERS[face];
        float[][] faceUvs = FACE_UVS[face];
        for (int corner = 0; corner < 4; corner++) {
            // Section-local only: cell coordinate plus a 0/1 corner offset.
            // The section origin is deliberately never added.
            positions[corner * 3] = x + corners[corner][0];
            positions[corner * 3 + 1] = y + corners[corner][1];
            positions[corner * 3 + 2] = z + corners[corner][2];
            uvs[corner * 2] = faceUvs[corner][0];
            uvs[corner * 2 + 1] = faceUvs[corner][1];
        }
        int tint = cell.tintArgb();
        int[] argb = {tint, tint, tint, tint};
        int packedLight = clampLight(neighbour.blockLight())
                | (clampLight(neighbour.skyLight()) << 8);
        int[] light = {packedLight, packedLight, packedLight, packedLight};
        return new PaintedQuad(positions, uvs, argb, light, paintFor(cell.kind()), face);
    }

    private static SurfacePaint paintFor(CellKind kind) {
        return switch (kind) {
            case FULL_OPAQUE -> PAINT_OPAQUE;
            case CUTOUT -> PAINT_CUTOUT;
            case TRANSLUCENT -> PAINT_TRANSLUCENT;
            case AIR, FLUID -> throw new IllegalStateException(
                    kind + " emits no cube faces and has no paint here");
        };
    }

    private static int clampLight(int level) {
        return Math.max(0, Math.min(15, level));
    }

    private static CellView requireCell(SectionData data, int x, int y, int z) {
        CellView cell = data.cell(x, y, z);
        if (cell == null) {
            throw new IllegalStateException(
                    "snapshot returned null cell at (" + x + "," + y + "," + z + ")");
        }
        return cell;
    }
}
