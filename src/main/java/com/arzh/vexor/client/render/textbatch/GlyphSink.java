package com.arzh.vexor.client.render.textbatch;

import java.util.List;

/**
 * The only output doorway for batched text. Implementations own all
 * drawing (buffer submission, texture binding); the batcher owns grouping
 * and ordering only.
 *
 * <p>Both methods may throw {@link RuntimeException}; the batcher treats
 * any throw from {@link #drawRun} as a fail-open signal and retries the
 * affected quads through {@link #drawOne}.
 */
public interface GlyphSink {

    /**
     * Draws one consecutive run of quads sharing atlas and state, in list
     * order. The list is owned by the batcher and must not be retained.
     */
    void drawRun(int atlasId, int stateKey, List<GlyphQuad> quads);

    /** Draws a single quad immediately (fallback / gate-off path). */
    void drawOne(GlyphQuad quad);
}
