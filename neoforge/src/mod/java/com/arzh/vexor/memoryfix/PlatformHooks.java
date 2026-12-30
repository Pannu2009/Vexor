package com.arzh.vexor.memoryfix;

public class PlatformHooks implements IPlatformHooks {
    @Override
    public String computeBlockstateCacheFieldName() {
        return "cache";
    }

    @Override
    public String computeStateHolderValuesName() {
        return "values";
    }
}
