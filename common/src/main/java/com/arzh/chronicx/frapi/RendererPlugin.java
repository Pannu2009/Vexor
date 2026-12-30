package com.arzh.chronicx.frapi;

/**
 * A pluggable source of mesh sinks: the built-in ChronicX mesher is one,
 * a bridge to an external renderer API (public Fabric Renderer API via
 * FFAPI on NeoForge) would be another. Selection is by priority among
 * available plugins; see {@link RendererRegistry}.
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own SPI from ChronicX-SPEC.md sections 5.4 and 10.2
 * (cooperate / yield / warn, never silently drop geometry). No Fabric API
 * or Sodium/Vexor code is reproduced; the bridge itself is a later
 * adapter written against the public API docs (see SPEC.md).
 */
public interface RendererPlugin {

    /** Stable unique id, e.g. {@code "chronicx:builtin"}. */
    String id();

    /** Higher wins when several plugins are available. Built-in uses 0. */
    int priority();

    /** False when its backing API/mod is absent; checked at selection time. */
    boolean isAvailable();

    /** Creates a fresh sink for one meshing task. Never returns null. */
    MeshSink createSink(RenderContext context);
}
