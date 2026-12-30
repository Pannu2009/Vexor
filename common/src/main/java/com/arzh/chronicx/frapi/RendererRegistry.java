package com.arzh.chronicx.frapi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Registry of {@link RendererPlugin}s with deterministic selection:
 * highest priority among available plugins, registration order breaks
 * ties. If nothing is available, {@link #select()} returns null and the
 * caller must fall back loudly (log + vanilla path), never silently
 * drop geometry (spec sections 5.4, 10.2).
 *
 * <p>Author: Ajay Pannu (Arzh) project, ChronicX Phase 2 lane D, 2026-12-28.
 * Clean-room: own registry from the spec. Registration is expected during
 * mod init on the main thread; selection may happen on worker threads,
 * so both are synchronised and snapshots are unmodifiable.
 */
public final class RendererRegistry {

    private final List<RendererPlugin> plugins = new ArrayList<RendererPlugin>();

    public synchronized void register(RendererPlugin plugin) {
        Objects.requireNonNull(plugin, "plugin");
        String id = Objects.requireNonNull(plugin.id(), "plugin id");
        for (RendererPlugin existing : plugins) {
            if (existing.id().equals(id)) {
                throw new IllegalArgumentException("duplicate renderer plugin id: " + id);
            }
        }
        plugins.add(plugin);
    }

    public synchronized boolean unregister(String id) {
        for (int i = 0; i < plugins.size(); i++) {
            if (plugins.get(i).id().equals(id)) {
                plugins.remove(i);
                return true;
            }
        }
        return false;
    }

    public synchronized List<RendererPlugin> plugins() {
        return Collections.unmodifiableList(new ArrayList<RendererPlugin>(plugins));
    }

    /** Best available plugin, or null when none is available. */
    public RendererPlugin select() {
        RendererPlugin best = null;
        for (RendererPlugin plugin : plugins()) {
            if (!plugin.isAvailable()) {
                continue;
            }
            if (best == null || plugin.priority() > best.priority()) {
                best = plugin;
            }
        }
        return best;
    }

    /** Best available plugin; throws with a clear message when there is none. */
    public RendererPlugin require() {
        RendererPlugin best = select();
        if (best == null) {
            throw new IllegalStateException(
                    "no renderer plugin available; register the built-in plugin "
                            + "or check the external renderer API is present");
        }
        return best;
    }
}
