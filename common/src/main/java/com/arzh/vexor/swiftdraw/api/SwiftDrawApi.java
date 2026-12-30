package com.arzh.vexor.swiftdraw.api;

/** Static access point for other mods. Registered once during early init. */
public final class SwiftDrawApi {

    private static ApiAccess impl;

    private SwiftDrawApi() {
    }

    public static void setApiImpl(ApiAccess apiImpl) {
        if (impl != null) {
            throw new IllegalStateException("SwiftDraw API implementation is already registered");
        }
        impl = apiImpl;
    }

    public static ApiAccess getApiImpl() {
        if (impl == null) {
            throw new IllegalStateException("SwiftDraw API is not initialized yet");
        }
        return impl;
    }
}
