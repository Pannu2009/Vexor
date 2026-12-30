package com.arzh.vexor.quickcraft;

/**
 * Mixed into ItemStack. While guarded, changing the stack size throws, so a
 * recipe that mutates its input during parallel matching fails loudly
 * instead of corrupting state on a worker thread.
 */
public interface StackGuard {

    void quickcraft$setGuarded(boolean guarded);
}
