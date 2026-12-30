package com.arzh.vexor.memoryfix.util;

import com.arzh.vexor.memoryfix.IPlatformHooks;

public final class Constants {
    public static final String MODID = "memoryfix";
    public static final String DISABLED_OVERRIDES_KEY = MODID + ":disabled_options";
    public static final IPlatformHooks PLATFORM_HOOKS = loadHooks();

    private Constants() {
    }

    private static IPlatformHooks loadHooks() {
        try {
            Class<?> hooks = Class.forName("com.arzh.vexor.memoryfix.PlatformHooks");
            return (IPlatformHooks) hooks.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
