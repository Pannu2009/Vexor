package com.arzh.vexor.cullforge.api.quad;

public interface QuadOpacity {
    default boolean cullforge$getTextureTranslucency() {
        return true;
    }

    default void cullforge$resetTranslucencyCache() {
    }
}
