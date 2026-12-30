package com.arzh.vexor.swiftdraw.apiimpl;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.api.ConfigAccess;

/** Answers boolean lookups from the live runtime toggle snapshot. */
public class RuntimeConfigAccessImpl implements ConfigAccess {

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        Boolean value = SwiftDraw.runtimeConfig.lookup(key);
        return value != null ? value : defaultValue;
    }

    @Override
    public int getInt(String key, int defaultValue) {
        return defaultValue;
    }

    @Override
    public long getLong(String key, long defaultValue) {
        return defaultValue;
    }

    @Override
    public String getString(String key, String defaultValue) {
        return defaultValue;
    }
}
