package com.arzh.vexor.chronicx.frapi;

/**
 * Presence probe for the Fabric Renderer API (FFAPI) modules Vexor ships
 * nested via JarJar (see {@code assets/ffapi} + {@code build.gradle}:
 * fabric-renderer-api-v1 and friends ride in {@code META-INF/jarjar}).
 *
 * <p>This class deliberately references no FFAPI type, so it loads and
 * answers safely even if the nested jars are absent or JarJar negotiated
 * them away. Callers must check {@link #isApiPresent()} before touching
 * any other class in this package; those reference FFAPI types directly
 * and would fail to link without the API. Absence is a normal state:
 * the chronicx bridge then routes to the built-in path
 * ({@link com.arzh.chronicx.lanec.bridge.FrapiBridge#select}).
 *
 * <p>Observe-mode: probing never registers a renderer and never
 * replaces the active one. Own code for Vexor 26.20.
 */
public final class FfapiPresence {

    private static final String RENDERER_ACCESS =
            "net.fabricmc.fabric.api.renderer.v1.RendererAccess";

    private static volatile Boolean cached;

    private FfapiPresence() { }

    public static boolean isApiPresent() {
        Boolean result = cached;
        if (result == null) {
            try {
                Class.forName(RENDERER_ACCESS, false,
                        FfapiPresence.class.getClassLoader());
                result = Boolean.TRUE;
            } catch (ClassNotFoundException | LinkageError e) {
                result = Boolean.FALSE;
            }
            cached = result;
        }
        return result;
    }
}
