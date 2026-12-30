package com.arzh.vexor.chronicx.visibility;

import java.util.Objects;

/**
 * Which face-to-face passages exist through one section, as a 36-bit mask.
 *
 * <p>Bit {@code entry.ordinal() * 6 + exit.ordinal()} is set when a sight
 * line that enters the section through its {@code entry} face can leave
 * through its {@code exit} face without crossing solid geometry. This pair
 * form is strictly stronger than a plain 6-bit "open faces" mask: an
 * L-shaped cave can allow west&rarr;north while forbidding west&rarr;east,
 * even though the west, north and east faces are all individually open
 * somewhere. A plain face mask cannot express that, so it over-admits
 * sections behind the bend.
 *
 * <p>How the mask is computed from voxel data is the caller's job (for
 * example a flood fill over the section's empty cells, recording which face
 * pairs end up in the same connected region). This type only stores and
 * queries the result, so it stays independent of any block representation.
 *
 * <p>Entry == exit (a U-turn back out of the entry face) is a meaningful
 * pair: it marks a dead end that is still worth rendering.
 */
public final class SectionConnectivity {

    private static final long ALL_BITS = (1L << 36) - 1L;

    /** Every passage open: an empty section. */
    public static final SectionConnectivity ALL_OPEN = new SectionConnectivity(ALL_BITS);

    /** No passage at all: a fully solid section. */
    public static final SectionConnectivity FULLY_BLOCKED = new SectionConnectivity(0L);

    private final long mask;

    private SectionConnectivity(long mask) {
        this.mask = mask & ALL_BITS;
    }

    public static SectionConnectivity ofMask(long mask) {
        return new SectionConnectivity(mask);
    }

    /**
     * Builds pair connectivity from a plain 6-bit open-face mask: every pair
     * of open faces (including a face with itself) is allowed. This is the
     * conservative fallback when only face openness is known; it never
     * forbids a passage that might exist, it just cannot rule any out.
     */
    public static SectionConnectivity fromOpenFaces(int openFaceMask) {
        if ((openFaceMask & ~Direction.ALL_FACES_MASK) != 0) {
            throw new IllegalArgumentException("face mask has bits outside 6 faces: " + openFaceMask);
        }
        long mask = 0L;
        for (Direction entry : Direction.values()) {
            if ((openFaceMask & entry.bit()) == 0) {
                continue;
            }
            for (Direction exit : Direction.values()) {
                if ((openFaceMask & exit.bit()) != 0) {
                    mask |= bit(entry, exit);
                }
            }
        }
        return new SectionConnectivity(mask);
    }

    public static Builder builder() {
        return new Builder();
    }

    private static long bit(Direction entry, Direction exit) {
        return 1L << (entry.ordinal() * 6 + exit.ordinal());
    }

    public long mask() {
        return mask;
    }

    public boolean isFullyBlocked() {
        return mask == 0L;
    }

    public boolean isAllOpen() {
        return mask == ALL_BITS;
    }

    /** Can a sight line entering through {@code entry} leave via {@code exit}? */
    public boolean allows(Direction entry, Direction exit) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(exit, "exit");
        return (mask & bit(entry, exit)) != 0L;
    }

    /**
     * Can {@code exit} be reached from inside the section at all (camera
     * standing in it, or entry face unknown)? True when some entry face
     * connects to {@code exit}, or the section is fully open.
     */
    public boolean allowsExitFromInside(Direction exit) {
        Objects.requireNonNull(exit, "exit");
        for (Direction entry : Direction.values()) {
            if (allows(entry, exit)) {
                return true;
            }
        }
        return false;
    }

    /** 6-bit mask of faces that take part in at least one passage. */
    public int openFaceMask() {
        int faces = 0;
        for (Direction entry : Direction.values()) {
            for (Direction exit : Direction.values()) {
                if (allows(entry, exit)) {
                    faces |= entry.bit() | exit.bit();
                }
            }
        }
        return faces;
    }

    /** Copy with one passage added. */
    public SectionConnectivity withPassage(Direction entry, Direction exit) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(exit, "exit");
        return new SectionConnectivity(mask | bit(entry, exit));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SectionConnectivity that && mask == that.mask;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(mask);
    }

    @Override
    public String toString() {
        return "SectionConnectivity[mask=0x" + Long.toHexString(mask) + "]";
    }

    public static final class Builder {
        private long mask;

        private Builder() {
        }

        /** Adds a passage; passages are symmetric, so both directions are set. */
        public Builder connect(Direction a, Direction b) {
            Objects.requireNonNull(a, "a");
            Objects.requireNonNull(b, "b");
            mask |= bit(a, b) | bit(b, a);
            return this;
        }

        /** Marks a face as a dead-end opening (passage only back out of itself). */
        public Builder deadEnd(Direction face) {
            Objects.requireNonNull(face, "face");
            mask |= bit(face, face);
            return this;
        }

        public SectionConnectivity build() {
            return new SectionConnectivity(mask);
        }
    }
}
