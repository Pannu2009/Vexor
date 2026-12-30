package com.arzh.vexor.memoryfix.mixin.config;

import java.io.IOException;
import java.util.List;

public interface IPlatformConfigHooks {
    static IPlatformConfigHooks loadHooks() {
        try {
            Class<?> handler = Class.forName(
                    "com.arzh.vexor.memoryfix.mixin.platform.ConfigFileHandler");
            return (IPlatformConfigHooks) handler.getConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    void readAndUpdateConfig(List<MemoryFixConfig.Option> options) throws IOException;

    void collectDisabledOverrides(OverrideCallback disableOption);

    interface OverrideCallback {
        void addOverride(String option, String mod);
    }
}
