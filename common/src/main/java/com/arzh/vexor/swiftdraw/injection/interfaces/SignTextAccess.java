package com.arzh.vexor.swiftdraw.injection.interfaces;

/** Cacheability flag the sign text feature hangs off vanilla sign text. */
public interface SignTextAccess {

    boolean swiftdraw$shouldCache();

    void swiftdraw$setShouldCache(boolean shouldCache);
}
