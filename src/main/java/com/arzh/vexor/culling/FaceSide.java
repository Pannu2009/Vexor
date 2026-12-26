package com.arzh.vexor.culling;

/** Six axis-aligned block faces. Opposite of face f is f^1 by construction. */
public enum FaceSide {
    WEST, EAST, DOWN, UP, NORTH, SOUTH;

    public FaceSide opposite() {
        return values()[ordinal() ^ 1];
    }
}
