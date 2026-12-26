package com.arzh.vexor.client.render.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Receiving end for emitted quads.
 *
 * <p>Emitters push finished, immutable drafts and learn nothing about
 * storage, baking, or drawing. Implementations must not retain a draft
 * beyond the call unless they copy or the draft's immutability makes
 * retention safe (it does — drafts never change after emission).
 */
@FunctionalInterface
public interface QuadSink {

    void accept(QuadDraft quad);

    /** A sink that collects every quad into a list, for tests and tooling. */
    final class Collecting implements QuadSink {
        private final List<QuadDraft> quads = new ArrayList<>();

        @Override
        public void accept(QuadDraft quad) {
            quads.add(Objects.requireNonNull(quad, "quad"));
        }

        /** Unmodifiable snapshot of everything accepted so far. */
        public List<QuadDraft> quads() {
            return List.copyOf(quads);
        }

        public int size() {
            return quads.size();
        }

        public void clear() {
            quads.clear();
        }
    }
}
