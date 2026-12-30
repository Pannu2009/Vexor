package com.arzh.vexor.cullforge.config;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.utils.MathUtils;

public class ConfigUpdater {
    public static void updateConfig(CullForgeConfig config) {
        if (config.version == 0) {
            config.itemFrameLODRange = MathUtils.clamp((int) Math.round(Math.sqrt(config.itemFrameLODRange)), 16, 256);
            config.itemFrame3FaceCullingRange =
                    MathUtils.clamp((float) Math.sqrt(config.itemFrame3FaceCullingRange), 2F, 16F);
        }
        if (config.version != CullForge.CURRENT_VERSION) {
            config.version = CullForge.CURRENT_VERSION;
            CullForge.saveConfig();
        }
    }
}
