package com.arzh.vexor.swiftdraw.api;

/**
 * @deprecated Vanilla GUI rendering batches by itself since 1.21 and
 * SwiftDraw extends that system, so manual HUD batching calls are no
 * longer needed. Kept as a no-op surface for compatibility.
 */
@Deprecated
public interface BatchingAccess {

    @Deprecated
    void beginHudBatching();

    @Deprecated
    void endHudBatching();

    @Deprecated
    boolean isHudBatching();

    @Deprecated
    boolean hasDataToDraw();

    @Deprecated
    void forceDrawBuffers();
}
