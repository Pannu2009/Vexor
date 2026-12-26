package com.arzh.vexor.client.render.host.lifecycle;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Fail-open wrapper around mesher / draw calls.
 *
 * <p>Contract: a VEXOR failure must degrade to vanilla rendering, never to
 * a crash or a black screen. Calls run through {@link #call} /
 * {@link #run}; a thrown exception is recorded, not propagated. After
 * {@code failureThreshold} consecutive failures the guard trips:
 * ownership is forced to vanilla via {@link RendererOwnership}, the
 * fallback listener is signalled once, and further calls are suppressed
 * (the wrapped work is not even invoked) until either the cooldown
 * elapses or {@link #reset()} is called manually.
 *
 * <p>Defaults are deliberately strict: threshold 1, cooldown 0 — one
 * failure disables VEXOR for the session until a manual reset, because a
 * mesher/draw bug that fired once will usually fire every frame. A
 * positive cooldown instead re-arms automatically once it has elapsed
 * (checked lazily on the next call / {@link #isEnabled()}).
 *
 * <p>Thread-safe; workers and the render thread may share one guard.
 */
public final class FailOpenGuard {

    /** Work that may throw; the guard turns the throw into fail-open. */
    @FunctionalInterface
    public interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    /** Void form of {@link ThrowingSupplier}, for draw calls. */
    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }

    private final RendererOwnership ownership; // nullable: guard usable alone
    private final int failureThreshold;
    private final long cooldownMillis;
    private final LongSupplier clockMillis;
    private final Consumer<String> fallbackListener; // nullable

    private final AtomicLong totalFailures = new AtomicLong();
    private final AtomicLong suppressedCalls = new AtomicLong();
    private final AtomicReference<Throwable> lastError = new AtomicReference<>();
    private final AtomicReference<String> lastErrorStage = new AtomicReference<>();

    private final Object stateLock = new Object();
    private int consecutiveFailures;
    private boolean tripped;
    private long trippedAtMillis;
    private String trippedReason;

    /** Session-disable guard: one failure trips until {@link #reset()}. */
    public FailOpenGuard(RendererOwnership ownership) {
        this(ownership, 1, 0L, System::currentTimeMillis, null);
    }

    /**
     * @param ownership        forced to vanilla on trip; may be null
     * @param failureThreshold consecutive failures needed to trip (&gt;= 1)
     * @param cooldownMillis   0 = stay tripped until manual reset;
     *                         &gt; 0 = auto re-arm after this long
     * @param fallbackListener signalled once per trip with the reason;
     *                         may be null
     */
    public FailOpenGuard(RendererOwnership ownership, int failureThreshold,
                         long cooldownMillis, Consumer<String> fallbackListener) {
        this(ownership, failureThreshold, cooldownMillis,
                System::currentTimeMillis, fallbackListener);
    }

    /** Full constructor with injectable clock, for tests. */
    public FailOpenGuard(RendererOwnership ownership, int failureThreshold,
                         long cooldownMillis, LongSupplier clockMillis,
                         Consumer<String> fallbackListener) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold < 1");
        }
        if (cooldownMillis < 0) {
            throw new IllegalArgumentException("cooldownMillis < 0");
        }
        this.ownership = ownership;
        this.failureThreshold = failureThreshold;
        this.cooldownMillis = cooldownMillis;
        this.clockMillis = Objects.requireNonNull(clockMillis, "clockMillis");
        this.fallbackListener = fallbackListener;
    }

    /**
     * Run {@code work} under the guard. Empty result means fail-open:
     * either the work threw, or the guard is tripped and the work was not
     * invoked at all. The caller draws vanilla for that section/frame.
     */
    public <T> Optional<T> call(String stage, ThrowingSupplier<T> work) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(work, "work");
        if (!isEnabled()) {
            suppressedCalls.incrementAndGet();
            return Optional.empty();
        }
        try {
            T value = work.get();
            onSuccess();
            return Optional.ofNullable(value);
        } catch (Throwable t) {
            onFailure(stage, t);
            return Optional.empty();
        }
    }

    /** Like {@link #call} but returns {@code fallback} instead of empty. */
    public <T> T callOrFallback(String stage, ThrowingSupplier<T> work, T fallback) {
        return call(stage, work).orElse(fallback);
    }

    /** Void form for draw calls; true if the work ran to completion. */
    public boolean run(String stage, ThrowingRunnable work) {
        Objects.requireNonNull(work, "work");
        return call(stage, () -> {
            work.run();
            return Boolean.TRUE;
        }).isPresent();
    }

    /**
     * True while VEXOR work may run. Lazily re-arms after the cooldown
     * (if any) has elapsed since the trip.
     */
    public boolean isEnabled() {
        synchronized (stateLock) {
            if (!tripped) {
                return true;
            }
            if (cooldownMillis > 0
                    && clockMillis.getAsLong() - trippedAtMillis >= cooldownMillis) {
                tripped = false;
                consecutiveFailures = 0;
                trippedReason = null;
                return true;
            }
            return false;
        }
    }

    public boolean isTripped() {
        return !isEnabled();
    }

    /**
     * Manual reset: clear the trip and the consecutive-failure count, and
     * re-evaluate ownership (which re-applies the settings/Majium XOR, so
     * reset alone cannot resurrect VEXOR over Majium or against the
     * user's setting). The last error is kept for diagnostics.
     */
    public void reset() {
        synchronized (stateLock) {
            tripped = false;
            consecutiveFailures = 0;
            trippedReason = null;
        }
        if (ownership != null) {
            ownership.evaluate();
        }
    }

    public Optional<Throwable> lastError() {
        return Optional.ofNullable(lastError.get());
    }

    /** "stage: ExceptionType: message" for the most recent failure. */
    public Optional<String> lastErrorMessage() {
        Throwable error = lastError.get();
        if (error == null) {
            return Optional.empty();
        }
        return Optional.of(lastErrorStage.get() + ": "
                + error.getClass().getSimpleName() + ": " + error.getMessage());
    }

    public Optional<String> trippedReason() {
        synchronized (stateLock) {
            return Optional.ofNullable(trippedReason);
        }
    }

    public long totalFailures() {
        return totalFailures.get();
    }

    public long suppressedCalls() {
        return suppressedCalls.get();
    }

    public int consecutiveFailures() {
        synchronized (stateLock) {
            return consecutiveFailures;
        }
    }

    private void onSuccess() {
        synchronized (stateLock) {
            consecutiveFailures = 0;
        }
    }

    private void onFailure(String stage, Throwable error) {
        totalFailures.incrementAndGet();
        lastError.set(error);
        lastErrorStage.set(stage);
        String tripReason = null;
        synchronized (stateLock) {
            consecutiveFailures++;
            if (!tripped && consecutiveFailures >= failureThreshold) {
                tripped = true;
                trippedAtMillis = clockMillis.getAsLong();
                trippedReason = "fail-open after " + consecutiveFailures
                        + " consecutive failure(s); last: " + stage + ": "
                        + error.getClass().getSimpleName()
                        + ": " + error.getMessage();
                tripReason = trippedReason;
            }
        }
        if (tripReason != null) {
            // Signal outside the lock: listeners may call back into us.
            if (ownership != null) {
                ownership.forceVanilla(tripReason);
            }
            if (fallbackListener != null) {
                try {
                    fallbackListener.accept(tripReason);
                } catch (Throwable ignored) {
                    // Signalling must never mask the original failure path.
                }
            }
        }
    }
}
