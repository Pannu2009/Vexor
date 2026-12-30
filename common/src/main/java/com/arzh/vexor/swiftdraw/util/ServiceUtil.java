package com.arzh.vexor.swiftdraw.util;

import java.util.List;
import java.util.ServiceLoader;

public final class ServiceUtil {

    private ServiceUtil() {
    }

    /** Loads the single registered provider of a service, failing loudly otherwise. */
    public static <T> T load(Class<T> service) {
        List<ServiceLoader.Provider<T>> providers = ServiceLoader.load(service).stream().toList();
        if (providers.isEmpty()) {
            throw new IllegalStateException("No implementation found for " + service.getName());
        }
        if (providers.size() > 1) {
            List<String> names = providers.stream().map(p -> p.type().getName()).toList();
            throw new IllegalStateException(
                "Multiple implementations found for " + service.getName() + ": " + names);
        }
        return providers.getFirst().get();
    }
}
