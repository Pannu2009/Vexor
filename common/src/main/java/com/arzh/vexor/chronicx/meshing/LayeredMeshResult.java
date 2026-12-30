/* ChronicX clean-room, Phase 2 lane B, 2026-12-28. Spec sections 4.2, 5.4.
 * Written from the ChronicX behaviour spec and general graphics knowledge. */
package com.arzh.vexor.chronicx.meshing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Meshing output split by {@link ModelLayer}: opaque, cutout and
 * translucent quad lists, each unmodifiable. Extends the Phase 1
 * opaque/translucent split with the cutout pass baked models need.
 */
public final class LayeredMeshResult {

    private final List<EmittedQuad> opaque;
    private final List<EmittedQuad> cutout;
    private final List<EmittedQuad> translucent;

    public LayeredMeshResult(List<EmittedQuad> opaque, List<EmittedQuad> cutout,
                             List<EmittedQuad> translucent) {
        this.opaque = copy(opaque, "opaque");
        this.cutout = copy(cutout, "cutout");
        this.translucent = copy(translucent, "translucent");
    }

    private static List<EmittedQuad> copy(List<EmittedQuad> in, String name) {
        return Collections.unmodifiableList(
                new ArrayList<EmittedQuad>(Objects.requireNonNull(in, name)));
    }

    public List<EmittedQuad> quads(ModelLayer layer) {
        switch (Objects.requireNonNull(layer, "layer")) {
            case OPAQUE:
                return opaque;
            case CUTOUT:
                return cutout;
            case TRANSLUCENT:
                return translucent;
            default:
                throw new IllegalStateException("unreachable");
        }
    }

    public int totalQuads() {
        return opaque.size() + cutout.size() + translucent.size();
    }

    public boolean isEmpty() {
        return totalQuads() == 0;
    }

    /** Combine two results layer by layer (model quads plus fluid quads). */
    public static LayeredMeshResult merge(LayeredMeshResult a, LayeredMeshResult b) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        return new LayeredMeshResult(
                concat(a.opaque, b.opaque),
                concat(a.cutout, b.cutout),
                concat(a.translucent, b.translucent));
    }

    private static List<EmittedQuad> concat(List<EmittedQuad> a, List<EmittedQuad> b) {
        List<EmittedQuad> out = new ArrayList<EmittedQuad>(a.size() + b.size());
        out.addAll(a);
        out.addAll(b);
        return out;
    }

    /** Mutable collector used by the meshers. Not thread-safe. */
    static final class Collector {
        private final List<EmittedQuad> opaque = new ArrayList<EmittedQuad>();
        private final List<EmittedQuad> cutout = new ArrayList<EmittedQuad>();
        private final List<EmittedQuad> translucent = new ArrayList<EmittedQuad>();

        void add(EmittedQuad quad) {
            switch (quad.layer()) {
                case OPAQUE:
                    opaque.add(quad);
                    break;
                case CUTOUT:
                    cutout.add(quad);
                    break;
                case TRANSLUCENT:
                    translucent.add(quad);
                    break;
                default:
                    throw new IllegalStateException("unreachable");
            }
        }

        LayeredMeshResult build() {
            return new LayeredMeshResult(opaque, cutout, translucent);
        }
    }
}
