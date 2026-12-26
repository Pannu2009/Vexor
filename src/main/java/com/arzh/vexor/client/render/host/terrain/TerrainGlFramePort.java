package com.arzh.vexor.client.render.host.terrain;

import com.arzh.vexor.client.render.draw.FrameState;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.host.gl.DrawExecutor;

import java.util.Optional;

/**
 * The GL seam the coordinator draws through: buffer/upload/draw calls
 * ({@link GlBridge}) plus frame setup/teardown and the two
 * {@link DrawExecutor} callbacks (per-section origin uniform, per-pass
 * state).
 *
 * <p>Contract per draw frame, all on the render thread:
 * {@link #beginFrame} once, then {@code DrawExecutor.execute} (which
 * calls the pass listener / origin setter / {@code drawQuads}), then
 * {@link #endFrame} once — including after a failure, so the port can
 * restore caller GL state. The coordinator guarantees the
 * begin/end pairing with try/finally.
 *
 * <p>{@link #drawBlockReason()} is the port's own readiness verdict:
 * program not built, atlas texture unknown, GL state restore not
 * implemented, wrong thread, and so on. A non-empty reason blocks
 * draw-attempt mode without tripping the fail-open guard — "not ready
 * yet" is not a failure.
 */
public interface TerrainGlFramePort extends GlBridge {

    /** Empty when this port can draw right now; otherwise why not. */
    Optional<String> drawBlockReason();

    /** Bind program/atlas, set frame uniforms, save caller GL state. */
    void beginFrame(FrameState frame);

    /** Restore caller GL state saved by {@link #beginFrame}. */
    void endFrame();

    /** Origin-uniform callback for {@link DrawExecutor}. */
    DrawExecutor.OriginSetter originSetter();

    /** Pass-state callback for {@link DrawExecutor}. */
    DrawExecutor.PassListener passListener();
}
