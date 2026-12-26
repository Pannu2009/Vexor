package com.arzh.vexor.client.render.model;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registry connecting model ids to the code that emits their quads.
 *
 * <p>Ids are namespaced strings of the form {@code namespace:path}, using
 * lowercase letters, digits, and {@code _ - . /} in the path. The format is
 * validated here so a typo fails at registration time, not as a missing
 * model in game.
 *
 * <p>Registration is expected during mod setup; emission may happen on
 * worker threads afterwards, so the registry is concurrent and emitters
 * must be safe to call from multiple threads at once.
 */
public final class ModelBridge {

    /** Emits every quad of one model into the given sink. */
    @FunctionalInterface
    public interface Emitter {
        void submitQuadsTo(QuadSink sink);
    }

    private final Map<String, Emitter> emitters = new ConcurrentHashMap<>();

    /**
     * Registers an emitter under an id. Registering the same id twice is
     * an error: silently replacing a model hides bugs.
     */
    public void register(String id, Emitter emitter) {
        checkId(id);
        Objects.requireNonNull(emitter, "emitter");
        if (emitters.putIfAbsent(id, emitter) != null) {
            throw new IllegalStateException("model id already registered: " + id);
        }
    }

    public boolean isRegistered(String id) {
        checkId(id);
        return emitters.containsKey(id);
    }

    /** Snapshot of all registered ids. */
    public Set<String> registeredIds() {
        return Set.copyOf(emitters.keySet());
    }

    /**
     * Emits the model registered under {@code id} into {@code sink}.
     *
     * @throws IllegalArgumentException if no model is registered under the id
     */
    public void submitQuadsTo(String id, QuadSink sink) {
        checkId(id);
        Objects.requireNonNull(sink, "sink");
        Emitter emitter = emitters.get(id);
        if (emitter == null) {
            throw new IllegalArgumentException("no model registered under id: " + id);
        }
        emitter.submitQuadsTo(sink);
    }

    static void checkId(String id) {
        Objects.requireNonNull(id, "id");
        int colon = id.indexOf(':');
        if (colon <= 0 || colon != id.lastIndexOf(':') || colon == id.length() - 1) {
            throw new IllegalArgumentException("model id must be namespace:path: " + id);
        }
        for (int i = 0; i < id.length(); i++) {
            if (i == colon) {
                continue;
            }
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.'
                    || (c == '/' && i > colon);
            if (!ok) {
                throw new IllegalArgumentException(
                        "illegal character '" + c + "' in model id: " + id);
            }
        }
    }
}
