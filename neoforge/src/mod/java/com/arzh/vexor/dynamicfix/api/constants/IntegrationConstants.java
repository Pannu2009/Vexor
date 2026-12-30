package com.arzh.vexor.dynamicfix.api.constants;

/** Keys other mods use to declare DynamicFix integration entrypoints in their metadata. */
public final class IntegrationConstants {
    public static final String INTEGRATIONS_KEY = "dynamicfix:integration";
    public static final String CLIENT_INTEGRATION_CLASS = "client_entrypoint";
    public static final String INTEGRATION_CLASS = "entrypoint";

    private IntegrationConstants() {
    }
}
