package com.arzh.vexor.client.render.host.lifecycle;

import com.arzh.vexor.client.render.core.VexorSettings;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Exactly-one terrain owner (XOR) guard.
 *
 * <p>Terrain is drawn by precisely one of {@link Owner#VANILLA},
 * {@link Owner#VEXOR}, or {@link Owner#MAJIUM} at any moment. That is
 * structural here, not a convention: ownership is a single value, so two
 * owners cannot be active at once and there is never a moment with none.
 *
 * <p>VEXOR may take ownership only when both conditions hold:
 * <ol>
 *   <li>the user setting is enabled, and</li>
 *   <li>the platform-supplied flag says the Majium renderer is not active.</li>
 * </ol>
 * If Majium is active it keeps ownership (standing VEXOR down in favour of
 * vanilla while Majium also draws would itself break the XOR). In every
 * other denied case ownership fails open to {@link Owner#VANILLA}. Every
 * decision carries a human-readable reason for logs / overlay display.
 *
 * <p>Thread-safe: decisions are serialised under one lock, the current
 * owner is readable from any thread, and listeners are notified (on the
 * deciding thread, after the lock is released) only when ownership
 * actually changes. A throwing listener cannot break the transition or
 * starve the remaining listeners.
 */
public final class RendererOwnership {

    /** The single terrain renderer allowed to draw. */
    public enum Owner {VANILLA, VEXOR, MAJIUM}

    /** Outcome of one evaluation: who owns terrain now, and why. */
    public record Decision(Owner owner, String reason) {
        public boolean vexorActive() {
            return owner == Owner.VEXOR;
        }
    }

    /** Notified after ownership changes; never for a no-change evaluation. */
    @FunctionalInterface
    public interface Listener {
        void onOwnerChanged(Owner previous, Owner current, String reason);
    }

    private final BooleanSupplier vexorEnabled;
    private final BooleanSupplier majiumRendererActive;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicReference<Owner> current = new AtomicReference<>(Owner.VANILLA);
    private final AtomicReference<String> lastReason =
            new AtomicReference<>("not evaluated yet; vanilla by default");
    private final Object transitionLock = new Object();
    /** Set by {@link #forceVanilla}; cleared by the next {@link #evaluate()}. */
    private volatile String forcedVanillaReason;

    /**
     * @param settings             live settings; {@code rendererEnabled} is
     *                             re-read on every evaluation
     * @param majiumRendererActive platform flag: true while the Majium
     *                             renderer owns terrain
     */
    public RendererOwnership(VexorSettings settings, BooleanSupplier majiumRendererActive) {
        this(() -> Objects.requireNonNull(settings, "settings").rendererEnabled,
                majiumRendererActive);
    }

    public RendererOwnership(BooleanSupplier vexorEnabled,
                             BooleanSupplier majiumRendererActive) {
        this.vexorEnabled = Objects.requireNonNull(vexorEnabled, "vexorEnabled");
        this.majiumRendererActive =
                Objects.requireNonNull(majiumRendererActive, "majiumRendererActive");
    }

    public Owner current() {
        return current.get();
    }

    public boolean isVexorActive() {
        return current.get() == Owner.VEXOR;
    }

    /** Reason recorded for the most recent decision. */
    public String lastReason() {
        return lastReason.get();
    }

    public void addListener(Listener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /**
     * Re-decide ownership from the live flags. Call on startup, on a
     * settings toggle, and whenever the platform's Majium-active flag may
     * have flipped. Also clears any {@link #forceVanilla} latch, so this
     * is the deliberate re-arm path after a fail-open trip.
     */
    public Decision evaluate() {
        forcedVanillaReason = null;
        if (majiumRendererActive.getAsBoolean()) {
            return transition(Owner.MAJIUM,
                    "Majium renderer is active; VEXOR stands down");
        }
        if (!vexorEnabled.getAsBoolean()) {
            return transition(Owner.VANILLA,
                    "VEXOR disabled in settings; vanilla renders (fail-open)");
        }
        return transition(Owner.VEXOR,
                "VEXOR enabled and no other terrain renderer active");
    }

    /** Convenience: {@link #evaluate()} and report whether VEXOR won. */
    public boolean tryActivateVexor() {
        return evaluate().vexorActive();
    }

    /**
     * Latch ownership to vanilla regardless of settings, until the next
     * {@link #evaluate()}. This is the fail-open signal path (see
     * {@link FailOpenGuard}); it never fights Majium — if Majium is the
     * active renderer it keeps ownership, since the point is only that
     * VEXOR stops drawing.
     */
    public Decision forceVanilla(String reason) {
        Objects.requireNonNull(reason, "reason");
        forcedVanillaReason = reason;
        if (majiumRendererActive.getAsBoolean()) {
            return transition(Owner.MAJIUM,
                    "VEXOR forced off (" + reason + "); Majium keeps terrain");
        }
        return transition(Owner.VANILLA, "VEXOR forced off: " + reason);
    }

    /** True while a {@link #forceVanilla} latch has not been re-evaluated. */
    public boolean isForcedVanilla() {
        return forcedVanillaReason != null;
    }

    private Decision transition(Owner next, String reason) {
        Owner previous;
        synchronized (transitionLock) {
            previous = current.get();
            current.set(next);
            lastReason.set(reason);
        }
        if (previous != next) {
            for (Listener listener : listeners) {
                try {
                    listener.onOwnerChanged(previous, next, reason);
                } catch (Throwable ignored) {
                    // A broken listener must not break ownership changes.
                }
            }
        }
        return new Decision(next, reason);
    }
}
