package com.arzh.vexor.swiftdraw.apiimpl;

import com.arzh.vexor.swiftdraw.api.ApiAccess;
import com.arzh.vexor.swiftdraw.api.BatchingAccess;
import com.arzh.vexor.swiftdraw.api.ConfigAccess;

public class ApiAccessImpl implements ApiAccess {

    @Deprecated
    private final BatchingAccess batching = new BatchingAccessImpl();
    private final ConfigAccess config = new ConfigAccessImpl();
    private final ConfigAccess runtimeConfig = new RuntimeConfigAccessImpl();

    @Override
    @Deprecated
    public BatchingAccess getBatching() {
        return batching;
    }

    @Override
    public ConfigAccess getConfig() {
        return config;
    }

    @Override
    public ConfigAccess getRuntimeConfig() {
        return runtimeConfig;
    }
}
