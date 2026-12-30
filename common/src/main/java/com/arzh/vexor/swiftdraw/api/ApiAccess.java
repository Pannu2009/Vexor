package com.arzh.vexor.swiftdraw.api;

public interface ApiAccess {

    /** @deprecated vanilla batches HUD rendering now; see {@link BatchingAccess}. */
    @Deprecated
    BatchingAccess getBatching();

    /** Live view of the on-disk config values. */
    ConfigAccess getConfig();

    /** Live view of the runtime toggle snapshot. */
    ConfigAccess getRuntimeConfig();
}
