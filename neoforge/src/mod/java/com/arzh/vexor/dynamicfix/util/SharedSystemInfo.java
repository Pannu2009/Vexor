package com.arzh.vexor.dynamicfix.util;

import oshi.SystemInfo;

/** One lazily created {@link SystemInfo} shared by all callers. */
public final class SharedSystemInfo {

    private SharedSystemInfo() {
    }

    private static final class LazyHolder {
        static final SystemInfo SHARED = new SystemInfo();
    }

    public static SystemInfo get() {
        return LazyHolder.SHARED;
    }
}
