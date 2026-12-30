package com.arzh.vexor.chronicload;

/** Thrown when the bounded queue is full: caller must retry later (backpressure). */
public final class LoadRejectedException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public LoadRejectedException(String message) { super(message); }
}
