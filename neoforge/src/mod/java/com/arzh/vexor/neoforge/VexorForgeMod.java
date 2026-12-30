package com.arzh.vexor.neoforge;

import com.arzh.vexor.chronicextra.gui.ChronicExtraScreen;
import com.arzh.vexor.debugmodule.DebugModule;
import com.arzh.vexor.orbmerge.OrbMergeInit;
import com.arzh.vexor.memoryfix.neoforge.MemoryFixInit;
import com.arzh.vexor.ticktrim.TickTrimInit;
import com.arzh.vexor.chronictick.ChronicTickInit;
import com.arzh.vexor.chronicx.ChronicXInit;
import com.arzh.vexor.chroniccore.ChronicSuiteInit;
import com.arzh.vexor.chronicx.host.ChronicXHost;
import com.arzh.vexor.dynamicfix.neoforge.init.DynamicFixForge;
import com.arzh.vexor.cullforge.CullForgeInit;
import com.arzh.vexor.overlay.OverlayInit;
import com.arzh.vexor.mindtrim.MindTrimInit;
import com.arzh.vexor.leakseal.LeakSealInit;
import com.arzh.vexor.quickcraft.QuickCraft;
import com.arzh.vexor.swiftdraw.SwiftDrawInit;
import com.arzh.vexor.terrainforge.TerrainForgeInit;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import java.io.File;
import java.nio.file.Files;

@Mod(value = "vexor", dist = Dist.CLIENT)
public class VexorForgeMod {
    public VexorForgeMod(IEventBus bus, ModContainer modContainer) {
        DebugModule.init("26.1");
        migrateConfigs();
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (minecraft, screen) -> ChronicExtraScreen.create(screen));
        DebugModule.loadModule("ChronicX", () -> { ChronicXInit.init(); ChronicXHost.init(bus); });
        DebugModule.loadModule("ChronicBrain", () -> ChronicSuiteInit.init());
        DebugModule.loadModule("ChronicTick", () -> new ChronicTickInit(bus, modContainer));
        DebugModule.loadModule("MemoryFix", () -> MemoryFixInit.init(bus, modContainer));
        DebugModule.loadModule("OrbMerge", () -> OrbMergeInit.init(bus, modContainer));
        DebugModule.loadModule("TickTrim", () -> TickTrimInit.init());
        DebugModule.loadModule("CullForge", () -> CullForgeInit.init());
        DebugModule.loadModule("DynamicFix", () -> DynamicFixForge.init(modContainer, bus));
        DebugModule.loadModule("Overlay", () -> OverlayInit.init(bus));
        DebugModule.loadModule("SwiftDraw", () -> SwiftDrawInit.init(bus, modContainer));
        DebugModule.loadModule("TerrainForge", () -> TerrainForgeInit.init(bus, modContainer));
        DebugModule.loadModule("QuickCraft", () -> QuickCraft.init(bus, modContainer));
        DebugModule.loadModule("MindTrim", () -> MindTrimInit.init(bus, modContainer));
        DebugModule.loadModule("LeakSeal", () -> LeakSealInit.init());

        DebugModule.logModuleSummary();
    }

    private static void migrateConfigs() {
        String[][] pairs = {
            {"immediatelyfast.json", "vexor-batching.json"},
            {"modernfix-mixins.properties", "vexor-fixes-mixins.properties"},
            {"vexor-fastsuite.toml", "vexor-recipes.toml"},
            {"vexor-aiimprovements.toml", "vexor-ai.toml"},
            {"vexor-scalablelux.properties", "vexor-light.properties"},
            {"ferritecore-mixin.toml", "vexor-memory-mixin.toml"},
        };
        for (String[] pair : pairs) {
            try {
                File oldFile = new File("./config/" + pair[0]);
                File newFile = new File("./config/" + pair[1]);
                if (oldFile.isFile() && !newFile.exists()) {
                    Files.copy(oldFile.toPath(), newFile.toPath());
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
