package com.arzh.vexor.chronicx.frapi;

import com.arzh.chronicx.lanec.bridge.BridgeQuad;
import com.arzh.chronicx.lanec.bridge.ExternalQuad;
import com.arzh.chronicx.lanec.bridge.FrapiBridge;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Host adapter between FFAPI (the nested fabric-renderer-api-v1 jar)
 * and the chronicx lane-C bridge ({@link FrapiBridge}). It answers the
 * two questions the bridge cannot: is the API present, and is a
 * renderer registered with it — then converts quads in/out via
 * {@link FfapiQuadConverter}.
 *
 * <p>Observe-mode contract: this adapter never registers a renderer,
 * never replaces the active one, and never intercepts emission on its
 * own. It only translates when the host explicitly hands it quads, so
 * wiring it in cannot change what the current renderer draws. Route
 * selection is delegated to {@link FrapiBridge#select}: API absent or
 * no renderer registered means the built-in path serves, which is a
 * normal state, not an error.
 *
 * <p>Only load this class after {@link FfapiPresence#isApiPresent()};
 * {@link #selectRoute()} is the safe entry point that performs that
 * check without linking FFAPI types on the absent path... except that
 * this class itself references FFAPI types in method signatures, so
 * hosts must gate on {@code FfapiPresence} before referencing it at
 * all. Own code for Vexor 26.20.
 */
public final class FfapiBridgeAdapter {

    private final FrapiBridge bridge = new FrapiBridge();
    private final Consumer<String> warningSink;
    private int warningsForwarded;

    public FfapiBridgeAdapter(Consumer<String> warningSink) {
        this.warningSink = Objects.requireNonNull(warningSink, "warningSink");
    }

    /** Warnings are dropped on the floor; use the other constructor to log them. */
    public FfapiBridgeAdapter() {
        this(message -> { });
    }

    public FrapiBridge bridge() {
        return bridge;
    }

    /** True when some renderer (ours or another mod's) is registered with FFAPI. */
    public boolean isRendererRegistered() {
        return RendererAccess.INSTANCE.hasRenderer();
    }

    /** Bridge vs built-in decision for the current runtime state. */
    public FrapiBridge.Selection selectRoute() {
        return FrapiBridge.select(FfapiPresence.isApiPresent(), isRendererRegistered());
    }

    /**
     * Translates FFAPI quads into normalised chronicx bridge quads
     * (grouped solid/cutout/translucent, translucent back-to-front
     * around the camera). Malformed quads are counted in the result
     * and warned through the sink, never thrown.
     */
    public FrapiBridge.Result translate(List<QuadView> quads,
                                        double camX, double camY, double camZ) {
        List<ExternalQuad> external = quads.stream()
                .map(FfapiQuadConverter::fromQuadView)
                .toList();
        return translateExternal(external, camX, camY, camZ);
    }

    public FrapiBridge.Result translateMesh(Mesh mesh,
                                            double camX, double camY, double camZ) {
        return translateExternal(FfapiQuadConverter.fromMesh(mesh), camX, camY, camZ);
    }

    /** Same translation for quads already in bridge DTO form. */
    public FrapiBridge.Result translateExternal(List<ExternalQuad> quads,
                                                double camX, double camY, double camZ) {
        FrapiBridge.Result result = bridge.translate(quads, camX, camY, camZ);
        drainWarnings();
        return result;
    }

    /**
     * Hands normalised quads back to an FFAPI consumer. Returns how
     * many were emitted; 0 means no renderer is registered and the
     * host should use its built-in path for all of them.
     */
    public int emitAll(List<BridgeQuad> quads, QuadEmitter emitter) {
        int emitted = 0;
        for (BridgeQuad quad : quads) {
            if (FfapiQuadConverter.emitTo(quad, emitter)) {
                emitted++;
            } else {
                break;
            }
        }
        return emitted;
    }

    /** Forwards each distinct bridge warning to the sink exactly once. */
    private void drainWarnings() {
        List<String> reported = bridge.warnings().reported();
        while (warningsForwarded < reported.size()) {
            warningSink.accept(reported.get(warningsForwarded));
            warningsForwarded++;
        }
    }
}
