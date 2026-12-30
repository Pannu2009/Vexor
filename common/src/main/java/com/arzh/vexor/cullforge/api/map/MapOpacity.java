package com.arzh.vexor.cullforge.api.map;

public interface MapOpacity {
    default boolean cullforge$hasTransparency() {
        return true;
    }
}
