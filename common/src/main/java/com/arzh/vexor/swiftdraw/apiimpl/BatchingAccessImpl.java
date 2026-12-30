package com.arzh.vexor.swiftdraw.apiimpl;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.api.BatchingAccess;

/** Deprecated no-op; warns once so callers can find and remove their calls. */
@Deprecated
public class BatchingAccessImpl implements BatchingAccess {

    private boolean warned;

    @Override
    @Deprecated
    public void beginHudBatching() {
        warnOnce();
    }

    @Override
    @Deprecated
    public void endHudBatching() {
        warnOnce();
    }

    @Override
    @Deprecated
    public boolean isHudBatching() {
        warnOnce();
        return false;
    }

    @Override
    @Deprecated
    public boolean hasDataToDraw() {
        warnOnce();
        return false;
    }

    @Override
    @Deprecated
    public void forceDrawBuffers() {
        warnOnce();
    }

    private void warnOnce() {
        if (warned) {
            return;
        }
        warned = true;
        SwiftDraw.LOGGER.error("A mod used the deprecated vexor batching API, which no longer does anything.");
        SwiftDraw.LOGGER.error("Vanilla GUI rendering batches by itself now and vexor extends that system. "
            + "Remove the batching API calls and render the HUD through GuiGraphics.");
        SwiftDraw.LOGGER.error("Stack trace of the first call:", new Exception());
    }
}
