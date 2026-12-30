package com.arzh.vexor.lightforge.common;

import com.arzh.vexor.lightforge.common.config.Config;

public final class LightForgeEntrypoint {

    private LightForgeEntrypoint() {
    }

    public static void init() {
        Config.init();
    }
}
