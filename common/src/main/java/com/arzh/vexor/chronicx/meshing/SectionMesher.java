package com.arzh.vexor.chronicx.meshing;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Turns a {@link VoxelSectionSnapshot} into quads by naive face culling:
 * every voxel is a unit cube, and a face is emitted only when the neighbour
 * on that side does not hide it.
 *
 * <p>Culling rules:
 * <ul>
 *   <li>Air emits nothing.</li>
 *   <li>An opaque face is emitted unless the neighbour is also opaque.
 *       In particular it is still emitted against a translucent neighbour,
 *       because the opaque surface shows through it.</li>
 *   <li>A translucent face is emitted only against air. Against an opaque
 *       neighbour the opaque cube's own face covers that plane; against
 *       another translucent cube the shared plane is internal and emitting
 *       it would blend the same surface twice.</li>
 * </ul>
 *
 * <p>Border faces are culled against the snapshot's neighbour shell, so a
 * solid section next to a solid section emits no faces on the shared plane.
 * Quads are separated by {@link RenderLayer} into the {@link MeshResult}.
 *
 * <p>This class is stateless and thread-safe; one instance (or the static
 * method) can mesh many sections concurrently.
 */
public final class SectionMesher {

    private static final Direction[] DIRECTIONS = Direction.values();

    /** Mesh one section. Runs in O(16^3) with no allocation beyond the quads. */
    public MeshResult mesh(VoxelSectionSnapshot section) {
        Objects.requireNonNull(section, "section");
        List<Quad> opaque = new ArrayList<Quad>();
        List<Quad> translucent = new ArrayList<Quad>();

        for (int y = 0; y < VoxelSectionSnapshot.SIZE; y++) {
            for (int z = 0; z < VoxelSectionSnapshot.SIZE; z++) {
                for (int x = 0; x < VoxelSectionSnapshot.SIZE; x++) {
                    VoxelType type = section.voxelAt(x, y, z);
                    if (type == null) {
                        throw new IllegalStateException(
                                "snapshot returned null at " + x + "," + y + "," + z);
                    }
                    if (type.isAir()) {
                        continue;
                    }
                    RenderLayer layer = RenderLayer.of(type);
                    List<Quad> out = (layer == RenderLayer.OPAQUE) ? opaque : translucent;
                    for (Direction direction : DIRECTIONS) {
                        VoxelType neighbour = section.voxelAt(
                                x + direction.dx(), y + direction.dy(), z + direction.dz());
                        if (neighbour == null) {
                            throw new IllegalStateException(
                                    "snapshot returned null for neighbour of "
                                            + x + "," + y + "," + z + " towards " + direction);
                        }
                        if (isFaceVisible(type, neighbour)) {
                            out.add(new Quad(x, y, z, direction, layer));
                        }
                    }
                }
            }
        }
        return new MeshResult(opaque, translucent);
    }

    /**
     * Whether the face of a {@code type} voxel pressed against a
     * {@code neighbour} voxel is visible. Exposed so callers and tests can
     * pin the rule down without meshing a whole section.
     */
    public static boolean isFaceVisible(VoxelType type, VoxelType neighbour) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(neighbour, "neighbour");
        switch (type) {
            case AIR:
                return false;
            case OPAQUE:
                return !neighbour.fullyOccludes();
            case TRANSLUCENT:
                return neighbour.isAir();
            default:
                throw new IllegalStateException("unreachable");
        }
    }
}
