package com.arzh.vexor.chronicstream;

/** Thrown when the bounded demand queue cannot accept more work. */
public final class BackpressureException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public BackpressureException(String message) { super(message); }
}
