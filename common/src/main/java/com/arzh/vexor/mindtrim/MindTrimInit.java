package com.arzh.vexor.mindtrim;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * MindTrim entry point: config-driven trimming of vanilla mob AI goals plus a
 * table-driven look controller. Called once from the Vexor mod constructor.
 */
public final class MindTrimInit {

    private MindTrimInit() {
    }

    public static void init(IEventBus modBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, MindTrimConfig.SPEC, "vexor-ai.toml");
        modBus.addListener(MindTrimInit::onCommonSetup);
        NeoForge.EVENT_BUS.addListener(GoalTrimmer::onEntityJoin);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        AngleTable.build();
    }
}
