package com.arzh.vexor.world;

/**
 * Whether the host sampler an adapter supplies may safely be memoised.
 *
 * <p>Memoisation returns a previously computed host value instead of
 * calling the host again. That is value-identical <em>only</em> if the
 * host value is a pure function of everything in the memo key: the
 * per-call context key, the wiring epoch, and the exact coordinate bits.
 * If the host sampler secretly depends on anything else (mutable state,
 * call order, a chunk or density context the adapter did not fold into
 * the context key, a seed that changed without an epoch advance), a memo
 * hit would serve a value the host would no longer produce.
 *
 * <p>The adapter — the only code that knows the host sampler — must make
 * this call explicitly. The default is {@link #UNVERIFIED}, which keeps
 * memoisation off.
 */
public enum HostPurity {

    /** Purity not established. Memoisation is refused; every query goes
     *  to the host sampler directly. This is the default. */
    UNVERIFIED,

    /**
     * The adapter attests that, within one wiring epoch, the host sampler
     * is deterministic and side-effect-free for a given
     * (context key, x, y, z), and that the adapter advances the epoch
     * before sampling under any changed seed/world/sampler state.
     * Only under this attestation may memoisation be switched on.
     */
    PURE_WITHIN_EPOCH
}
