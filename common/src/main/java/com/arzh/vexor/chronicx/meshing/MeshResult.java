package com.arzh.vexor.chronicx.meshing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The output of meshing one section: opaque quads and translucent quads in
 * separate, unmodifiable lists. Either list may be empty (for example, an
 * all-air section produces two empty lists).
 */
public final class MeshResult {

    private final List<Quad> opaqueQuads;
    private final List<Quad> translucentQuads;

    public MeshResult(List<Quad> opaqueQuads, List<Quad> translucentQuads) {
        this.opaqueQuads = Collections.unmodifiableList(
                new ArrayList<Quad>(Objects.requireNonNull(opaqueQuads, "opaqueQuads")));
        this.translucentQuads = Collections.unmodifiableList(
                new ArrayList<Quad>(Objects.requireNonNull(translucentQuads, "translucentQuads")));
    }

    public List<Quad> opaqueQuads() {
        return opaqueQuads;
    }

    public List<Quad> translucentQuads() {
        return translucentQuads;
    }

    /** Quads for one layer, for callers that iterate layers generically. */
    public List<Quad> quads(RenderLayer layer) {
        switch (Objects.requireNonNull(layer, "layer")) {
            case OPAQUE:
                return opaqueQuads;
            case TRANSLUCENT:
                return translucentQuads;
            default:
                throw new IllegalStateException("unreachable");
        }
    }

    public int totalQuads() {
        return opaqueQuads.size() + translucentQuads.size();
    }

    public boolean isEmpty() {
        return totalQuads() == 0;
    }
}
