package com.arzh.vexor.lightforge.common.blockstate;

public interface ExtendedAbstractBlockState {

    boolean isConditionallyFullOpaque();

    int getOpacityIfCached();

    boolean lightforge$actuallyDynamicLightEmission();
}
