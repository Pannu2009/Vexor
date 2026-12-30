package com.arzh.vexor.cullforge.api.config;

public interface ConfigModLimit {
    String getLimitedModId();

    default String getTranslationKey() {
        return "";
    }
}
