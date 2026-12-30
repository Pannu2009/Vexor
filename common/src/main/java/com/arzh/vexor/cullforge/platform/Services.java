package com.arzh.vexor.cullforge.platform;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.platform.services.IPlatformHelper;

import java.util.ServiceLoader;

public class Services {
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);

    public static <T> T load(Class<T> clazz) {
        T provider = ServiceLoader.load(clazz).findFirst()
                .orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
        CullForge.LOGGER.debug("Loaded {} for service {}", provider, clazz);
        return provider;
    }
}
