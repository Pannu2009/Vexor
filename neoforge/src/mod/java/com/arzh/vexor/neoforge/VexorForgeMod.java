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
import com.arzh.vexor.runtime.VexorRuntime;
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
        DebugModule.init("26.6");
        migrateConfigs();
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (minecraft, screen) -> ChronicExtraScreen.create(screen));
        // Same modules, same order, same DebugModule load records as before;
        // VexorRuntime adds the duplicate-init guard and partial-failure
        // isolation (one module failing no longer aborts the rest).
        VexorRuntime runtime = VexorRuntime.shared(DebugModule::log);
        if (runtime.state() == VexorRuntime.RuntimeState.NEW) {
            runtime.register("ChronicX", () -> DebugModule.loadModule("ChronicX", () -> { ChronicXInit.init(); ChronicXHost.init(bus); }));
            runtime.register("ChronicBrain", () -> DebugModule.loadModule("ChronicBrain", () -> {
            // ChronicExtra Memory/Compatibility sections drive the brain;
            // any config fault falls back to observe-only defaults.
            try {
                com.arzh.vexor.chronicextra.ChronicExtraOptions opt =
                        com.arzh.vexor.chronicextra.ChronicExtraOptions.get();
                com.arzh.vexor.chronicbrain.BrainConfig cfg =
                        new com.arzh.vexor.chronicbrain.BrainConfig(
                                opt.memory.brainEnabled,
                                com.arzh.vexor.chroniccore.Aggressiveness.parse(
                                        opt.memory.brainAggressiveness),
                                opt.memory.heapBudgetMb,
                                opt.effectiveBrainObserveOnly(),
                                250L, 5_000L, 60_000L);
                ChronicSuiteInit.init(ChronicSuiteInit.defaultDiskRoot(), cfg,
                        opt.memory.derivedCacheMb, opt.memory.diskCacheEnabled);
            } catch (Throwable t) {
                ChronicSuiteInit.init();
            }
        }));
            runtime.register("ChronicTick", () -> DebugModule.loadModule("ChronicTick", () -> new ChronicTickInit(bus, modContainer)));
            runtime.register("MemoryFix", () -> DebugModule.loadModule("MemoryFix", () -> MemoryFixInit.init(bus, modContainer)));
            runtime.register("OrbMerge", () -> DebugModule.loadModule("OrbMerge", () -> OrbMergeInit.init(bus, modContainer)));
            runtime.register("TickTrim", () -> DebugModule.loadModule("TickTrim", () -> TickTrimInit.init()));
            runtime.register("CullForge", () -> DebugModule.loadModule("CullForge", () -> CullForgeInit.init()));
            runtime.register("DynamicFix", () -> DebugModule.loadModule("DynamicFix", () -> DynamicFixForge.init(modContainer, bus)));
            runtime.register("Overlay", () -> DebugModule.loadModule("Overlay", () -> OverlayInit.init(bus)));
            runtime.register("SwiftDraw", () -> DebugModule.loadModule("SwiftDraw", () -> SwiftDrawInit.init(bus, modContainer)));
            runtime.register("TerrainForge", () -> DebugModule.loadModule("TerrainForge", () -> TerrainForgeInit.init(bus, modContainer)));
            runtime.register("QuickCraft", () -> DebugModule.loadModule("QuickCraft", () -> QuickCraft.init(bus, modContainer)));
            runtime.register("MindTrim", () -> DebugModule.loadModule("MindTrim", () -> MindTrimInit.init(bus, modContainer)));
            runtime.register("LeakSeal", () -> DebugModule.loadModule("LeakSeal", () -> LeakSealInit.init()));
            runtime.start();
            Runtime.getRuntime().addShutdownHook(
                    new Thread(runtime::shutdown, "vexor-runtime-shutdown"));
        } else {
            DebugModule.warn("VexorRuntime",
                    "Duplicate mod construction ignored; runtime already " + runtime.state());
        }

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
