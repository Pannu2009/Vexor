package com.arzh.vexor.client.render.textbatch.mc;

import com.arzh.vexor.client.render.textbatch.GlyphQuad;
import com.arzh.vexor.client.render.textbatch.TextBatchSession;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * NeoForge render-event wiring for text batching (lane 7).
 *
 * <p>Hook points — all observation/flush points, nothing is cancelled and
 * vanilla text rendering is never intercepted, replaced, or reordered by
 * these handlers:
 * <ul>
 *   <li>{@code RenderLevelStageEvent} at {@code AFTER_BLOCK_ENTITIES}
 *       (signs are block entities) — flush level-submitted quads.</li>
 *   <li>{@code RenderGuiEvent.Post} — flush GUI/HUD-submitted quads.</li>
 *   <li>{@code RenderFrameEvent.Post} — frame-end safety net.</li>
 *   <li>{@code ClientPlayerNetworkEvent.LoggingOut} / {@code .Clone} —
 *       flush leftovers, re-arm a tripped gate.</li>
 * </ul>
 *
 * <p>Event shapes verified locally in neoforge-21.1.268-sources.jar:
 * {@code RenderGuiEvent.Post}, {@code RenderFrameEvent.Post},
 * {@code RenderLevelStageEvent.getStage()} + {@code Stage.AFTER_BLOCK_ENTITIES},
 * {@code ClientPlayerNetworkEvent.LoggingOut/.Clone},
 * {@code NeoForge.EVENT_BUS} (game bus; these are not mod-bus events).
 * // VERIFY L7-3: handlers run on the render thread in 21.1.x (session is
 * render-thread only) and listener registration order vs other VEXOR
 * handlers does not matter for flush-only handlers.
 *
 * <p><b>Honest scope:</b> render events alone cannot batch vanilla
 * HUD/sign glyphs — vanilla font drawing exposes no per-glyph event, so
 * nothing here feeds the batcher yet. This wiring batches only quads
 * VEXOR call sites submit via {@link #submit}; intercepting vanilla text
 * would need a separate, explicitly approved mixin lane. Fail-open to
 * vanilla text is therefore structural: gate off / tripped / hook failure
 * leaves vanilla text exactly as-is and degrades VEXOR quads to immediate
 * drawing. Runtime NOT_RUN.
 */
public final class TextBatchHooks {

    private final TextBatchSession session;
    private final LiveBufferGlyphSink sink;
    private final Consumer<String> log;
    private long handlerFailures;
    private long skippedFlushes;
    private boolean handlerFailureLogged;

    private TextBatchHooks(TextBatchSession session, LiveBufferGlyphSink sink,
                           Consumer<String> log) {
        this.session = session;
        this.sink = sink;
        this.log = log;
    }

    /**
     * Creates the session and registers all handlers on the game bus.
     *
     * @param userEnabled  settings toggle, read on every submit/flush;
     *                     pass {@code () -> false} until a real setting
     *                     exists so the lane ships inert
     * @param atlasTexture atlasId -&gt; texture, caller-owned (no default
     *                     is invented here)
     * @param log          log-once failure/reset messages
     */
    public static TextBatchHooks register(BooleanSupplier userEnabled,
                                          IntFunction<ResourceLocation> atlasTexture,
                                          Consumer<String> log) {
        Objects.requireNonNull(userEnabled, "userEnabled");
        Objects.requireNonNull(atlasTexture, "atlasTexture");
        Objects.requireNonNull(log, "log");
        LiveBufferGlyphSink sink = new LiveBufferGlyphSink(atlasTexture);
        TextBatchHooks hooks = new TextBatchHooks(
                new TextBatchSession(sink, userEnabled, log), sink, log);
        NeoForge.EVENT_BUS.addListener(hooks::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(hooks::onRenderGuiPost);
        NeoForge.EVENT_BUS.addListener(hooks::onRenderFramePost);
        NeoForge.EVENT_BUS.addListener(hooks::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(hooks::onPlayerClone);
        return hooks;
    }

    /** VEXOR call sites submit glyph quads here. Never throws. */
    public void submit(GlyphQuad quad) {
        session.submit(quad);
    }

    public TextBatchSession.SessionSnapshot snapshot() {
        return session.snapshot();
    }

    public long handlerFailures() {
        return handlerFailures;
    }

    /** Flushes deferred because no live buffer source existed. */
    public long skippedFlushes() {
        return skippedFlushes;
    }

    private void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            guard("level-flush", () -> flushIfReady(session::flushAfterLevel));
        }
    }

    private void onRenderGuiPost(RenderGuiEvent.Post event) {
        guard("gui-flush", () -> flushIfReady(session::flushAfterGui));
    }

    private void onRenderFramePost(RenderFrameEvent.Post event) {
        guard("frame-end", () -> flushIfReady(session::endFrame));
    }

    private void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        guard("logout-reset", () -> flushIfReady(() -> session.lifecycleReset("logout")));
    }

    private void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        guard("clone-reset", () -> flushIfReady(() -> session.lifecycleReset("clone")));
    }

    /**
     * Flushing with no live buffer would trip the gate and drop quads;
     * defer instead and count it. Pending quads retry at the next hook.
     * // VERIFY L7-4: a buffer source exists at every hook point above in
     * normal play, so skippedFlushes stays 0 outside shutdown/menu edges.
     */
    private void flushIfReady(Runnable flush) {
        if (session.pendingQuads() > 0 && !sink.bufferReady()) {
            skippedFlushes++;
            return;
        }
        flush.run();
    }

    private void guard(String stage, Runnable work) {
        try {
            work.run();
        } catch (Throwable failure) {
            handlerFailures++;
            if (!handlerFailureLogged) {
                handlerFailureLogged = true;
                log.accept("VEXOR text batching hook failed (" + stage
                        + "), vanilla text unaffected: " + failure);
            }
        }
    }
}
