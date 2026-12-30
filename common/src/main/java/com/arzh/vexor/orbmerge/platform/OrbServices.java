package com.arzh.vexor.orbmerge.platform;

import java.util.ServiceLoader;

import com.arzh.vexor.orbmerge.OrbMerge;

/** Loads the platform bridges registered under META-INF/services. */
public final class OrbServices {

    public static final EventBridge EVENTS = load(EventBridge.class);
    public static final PlatformBridge PLATFORM = load(PlatformBridge.class);

    private OrbServices() {
    }

    public static <T> T load(Class<T> type) {
        T service = ServiceLoader.load(type)
            .findFirst()
            .orElseThrow(() -> new NullPointerException("Failed to load service for " + type.getName()));
        OrbMerge.LOGGER.debug("Loaded {} for service {}", service, type);
        return service;
    }
}
