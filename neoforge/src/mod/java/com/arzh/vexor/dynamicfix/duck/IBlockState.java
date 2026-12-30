package com.arzh.vexor.dynamicfix.duck;

/** Extra cache controls mixed into block states. */
public interface IBlockState {

    void clearCache();

    boolean isCacheInvalid();
}
