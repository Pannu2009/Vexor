package com.arzh.vexor.cullforge.api.config;

public interface ConfigModIncompatibility {
    String getIncompatibleModId();

    default String getMessage() {
        return "";
    }
}
