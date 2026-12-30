package com.arzh.vexor.dynamicfix.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Constructor;

/** Locates the platform hook implementation by trying known loader packages. */
class PlatformHookLoader {
    private static final Logger LOGGER = LogManager.getLogger("vexor");
    private static final String[] CANDIDATE_PACKAGES = {"neoforge", "fabric"};

    static DynamicFixPlatformHooks findInstance() {
        for (String candidate : CANDIDATE_PACKAGES) {
            try {
                Class<?> impl = Class.forName(
                        "com.arzh.vexor.dynamicfix.platform." + candidate + ".DynamicFixPlatformHooksImpl");
                Constructor<?> constructor = impl.getConstructor();
                constructor.setAccessible(true);
                return (DynamicFixPlatformHooks) constructor.newInstance();
            } catch (ClassNotFoundException missing) {
                LOGGER.error("vexor platform hooks not found for {}: {}", candidate, missing.getMessage());
            } catch (ReflectiveOperationException | ClassCastException failure) {
                LOGGER.error("vexor platform hooks failed to load for {}", candidate, failure);
            }
        }
        String message = "vexor has failed to load platform hooks. It cannot function, the game will now close";
        LOGGER.fatal(message);
        System.err.println(message);
        Runtime.getRuntime().exit(1);
        throw new AssertionError("Somehow couldn't exit");
    }
}
