package com.arzh.chronicx.frapi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Destination for quads produced while meshing one section.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own interface from ChronicX-SPEC.md sections 4-5.
 *
 * <p>Threading: a sink belongs to one meshing task on one worker thread
 * (spec section 3.3). Implementations need not be thread-safe; producers
 * must not share a sink across threads.
 */
public interface MeshSink {

    void accept(QuadData quad);

    default void acceptAll(Iterable<QuadData> quads) {
        for (QuadData quad : quads) {
            accept(quad);
        }
    }

    /** Simple collecting sink: tests, fallback path, small meshes. */
    final class Collecting implements MeshSink {
        private final List<QuadData> quads = new ArrayList<QuadData>();

        @Override
        public void accept(QuadData quad) {
            if (quad == null) {
                throw new IllegalArgumentException("quad must not be null");
            }
            quads.add(quad);
        }

        public List<QuadData> quads() {
            return Collections.unmodifiableList(quads);
        }

        public int size() { return quads.size(); }

        public int countByBlendMode(BlendMode mode) {
            int n = 0;
            for (QuadData q : quads) {
                if (q.blendMode() == mode) n++;
            }
            return n;
        }

        public void clear() { quads.clear(); }
    }
}
