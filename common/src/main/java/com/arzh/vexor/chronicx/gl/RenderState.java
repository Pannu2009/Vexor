package com.arzh.vexor.chronicx.gl;

import java.util.Objects;

/**
 * Immutable fixed-function state for one render pass, plus a tracker that
 * only issues the GL calls that actually change something.
 *
 * <p>Presets match the three terrain passes:
 * <ul>
 *   <li>{@link #OPAQUE} — depth test+write, no blend, back-face cull.</li>
 *   <li>{@link #CUTOUT} — same GL state as opaque; the alpha discard lives
 *       in the shader (uAlphaCutoff), so they share state on purpose.</li>
 *   <li>{@link #TRANSLUCENT} — depth test but <em>no</em> depth write (so
 *       overlapping translucent surfaces blend instead of z-fighting each
 *       other out), standard alpha blend, no cull (you can see inside
 *       water/glass geometry from behind a face).</li>
 * </ul>
 * Depth func is LEQUAL rather than LESS so geometry redrawn at exactly the
 * same depth (e.g. a second pass over the same surface) is not rejected
 * by its own earlier write.
 */
public final class RenderState {

    public final boolean depthTest;
    public final boolean depthWrite;
    public final int depthFunc;
    public final boolean blend;
    public final int blendSrc;
    public final int blendDst;
    public final boolean cull;
    public final int cullFace;

    private RenderState(Builder b) {
        depthTest = b.depthTest; depthWrite = b.depthWrite; depthFunc = b.depthFunc;
        blend = b.blend; blendSrc = b.blendSrc; blendDst = b.blendDst;
        cull = b.cull; cullFace = b.cullFace;
    }

    public static final RenderState OPAQUE = new Builder().build();
    public static final RenderState CUTOUT = OPAQUE;
    public static final RenderState TRANSLUCENT = new Builder()
            .depthWrite(false).blend(true).cull(false).build();

    public static final class Builder {
        private boolean depthTest = true, depthWrite = true, blend = false, cull = true;
        private int depthFunc = Gl.LEQUAL, blendSrc = Gl.SRC_ALPHA;
        private int blendDst = Gl.ONE_MINUS_SRC_ALPHA, cullFace = Gl.BACK;
        public Builder depthTest(boolean v) { depthTest = v; return this; }
        public Builder depthWrite(boolean v) { depthWrite = v; return this; }
        public Builder depthFunc(int v) { depthFunc = v; return this; }
        public Builder blend(boolean v) { blend = v; return this; }
        public Builder blendFunc(int src, int dst) { blendSrc = src; blendDst = dst; return this; }
        public Builder cull(boolean v) { cull = v; return this; }
        public Builder cullFace(int v) { cullFace = v; return this; }
        public RenderState build() { return new RenderState(this); }
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof RenderState)) return false;
        RenderState s = (RenderState) o;
        return depthTest == s.depthTest && depthWrite == s.depthWrite && depthFunc == s.depthFunc
                && blend == s.blend && blendSrc == s.blendSrc && blendDst == s.blendDst
                && cull == s.cull && cullFace == s.cullFace;
    }

    @Override public int hashCode() {
        return Objects.hash(depthTest, depthWrite, depthFunc, blend, blendSrc, blendDst, cull, cullFace);
    }

    /**
     * Remembers the last applied state and diffs against it. The first
     * apply after construction or {@link #invalidate()} issues every call,
     * because whoever ran before us (vanilla, another mod) left unknown
     * state behind — assuming GL defaults there is a classic source of
     * "works alone, breaks with X" bugs. Call invalidate() whenever code
     * outside ChronicX has drawn since our last pass.
     */
    public static final class Tracker {
        private final Gl gl;
        private RenderState current; // null = unknown

        public Tracker(Gl gl) {
            if (gl == null) throw new IllegalArgumentException("gl is required");
            this.gl = gl;
        }

        public void invalidate() { current = null; }
        public RenderState current() { return current; }

        /** @return number of GL state calls issued (0 when already in this state). */
        public int apply(RenderState next) {
            if (next == null) throw new IllegalArgumentException("state is required");
            if (next.equals(current)) return 0;
            int calls = 0;
            RenderState prev = current;
            if (prev == null || prev.depthTest != next.depthTest) {
                if (next.depthTest) gl.enable(Gl.DEPTH_TEST); else gl.disable(Gl.DEPTH_TEST);
                calls++;
            }
            if (prev == null || prev.depthWrite != next.depthWrite) {
                gl.depthMask(next.depthWrite); calls++;
            }
            if (prev == null || prev.depthFunc != next.depthFunc) {
                gl.depthFunc(next.depthFunc); calls++;
            }
            if (prev == null || prev.blend != next.blend) {
                if (next.blend) gl.enable(Gl.BLEND); else gl.disable(Gl.BLEND);
                calls++;
            }
            if (next.blend && (prev == null || !prev.blend
                    || prev.blendSrc != next.blendSrc || prev.blendDst != next.blendDst)) {
                gl.blendFunc(next.blendSrc, next.blendDst); calls++;
            }
            if (prev == null || prev.cull != next.cull) {
                if (next.cull) gl.enable(Gl.CULL_FACE); else gl.disable(Gl.CULL_FACE);
                calls++;
            }
            if (next.cull && (prev == null || !prev.cull || prev.cullFace != next.cullFace)) {
                gl.cullFace(next.cullFace); calls++;
            }
            current = next;
            return calls;
        }
    }
}
