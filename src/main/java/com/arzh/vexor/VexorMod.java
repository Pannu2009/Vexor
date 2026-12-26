package com.arzh.vexor;

import com.arzh.vexor.config.EarlyConfig;
import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.core.ModuleRegistry;
import com.arzh.vexor.diagnostics.Diagnostics;
import com.arzh.vexor.diagnostics.MixinDiagnosticsLog;
import com.arzh.vexor.feature.compat.CompatLogic;
import com.arzh.vexor.feature.xp.XpOrbMerger;
import com.arzh.vexor.profiler.Profiler;
import com.arzh.vexor.watchdog.Watchdog;
import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

/**
 * VEXOR 0.5.1-rc6 (swarm integration wave 1: eligible sections
 * 12/17/22/23 only). M0 foundation plus the first feature set: entity occlusion
 * and distance culling, painting/item-frame back culling, small no-op skips,
 * popup/rain visual toggles, and server-side XP orb merging. Client features
 * live behind client-only mixins; common code never touches client classes.
 * Every feature is config-gated, early-kill/safe-mode gated, and fails open.
 */
@Mod(VexorMod.ID)
public final class VexorMod {
    public static final String ID = "vexor";
    public static final String VERSION = "0.5.1-rc6";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final ModuleRegistry registry = new ModuleRegistry();
    private final Profiler profiler = new Profiler();
    private final Watchdog watchdog = new Watchdog(System::currentTimeMillis);

    public VexorMod(IEventBus bus, ModContainer container) {
        long start = System.nanoTime();
        container.registerConfig(ModConfig.Type.CLIENT, VexorConfig.CLIENT_SPEC);
        container.registerConfig(ModConfig.Type.COMMON, VexorConfig.COMMON_SPEC);
        bus.addListener((ModConfigEvent.Loading e) -> VexorConfig.refresh());
        bus.addListener((ModConfigEvent.Reloading e) -> VexorConfig.refresh());
        VexorConfig.refresh();

        Path earlyFile = FMLPaths.CONFIGDIR.get().resolve("vexor").resolve("early.properties");
        EarlyConfig.Snapshot early = EarlyConfig.load(earlyFile, 1L);
        VexorConfig.setGates(early.safeMode(), early.killedModules());

        register("core", ModuleRegistry.Side.BOTH, true, () -> {});
        // Client render features are mixin-driven; init is a registry marker.
        // No client classes are referenced here, so a dedicated server is safe.
        register("entity-occlusion", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("distance-culling", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("extra-culling", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("small-skips", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("particle-cap", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("popups-weather", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("adaptive", ModuleRegistry.Side.CLIENT, false, () -> {});
        // Swarm integration (provenance-eligible sections only, see
        // docs/SWARM-INTEGRATION.md): 23 immersive render (opt-in OFF),
        // 12 worldgen queue + 22 batching (dormant, no toggle exposed).
        register("immersive-render", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("worldgen-queue", ModuleRegistry.Side.BOTH, false,
                com.arzh.vexor.feature.worldgen.WorldgenQueueAdapter::register);
        register("renderer", ModuleRegistry.Side.CLIENT, false, () -> {});
        register("batching", ModuleRegistry.Side.CLIENT, false,
                com.arzh.vexor.feature.batching.BatchingAdapter::register);
        register("xp-orb-merge", ModuleRegistry.Side.BOTH, false, () -> {
            NeoForge.EVENT_BUS.addListener(
                    (LevelTickEvent.Post e) -> XpOrbMerger.onLevelTick(e));
            NeoForge.EVENT_BUS.addListener(XpOrbMerger::onLevelUnload);
        });

        // Compat overlap gating (CompatLogic is the single source of
        // truth; HARD conflicts are loader-blocked via neoforge.mods.toml,
        // FEATURE_OVERLAP mods gate the overlapping VEXOR modules here).
        java.util.Set<String> compatGated = java.util.Set.of();
        try {
            java.util.List<String> presentIds = net.neoforged.fml.ModList.get().getMods()
                    .stream().map(net.neoforged.neoforgespi.language.IModInfo::getModId).toList();
            for (CompatLogic.Incompatibility conflict : CompatLogic.conflictsIn(presentIds)) {
                LOGGER.warn("VEXOR compat: {} present ({}): {}", conflict.displayName(),
                        conflict.severity(), conflict.reason());
            }
            compatGated = CompatLogic.gatedModulesIn(presentIds);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("VEXOR compat scan unavailable; no overlap gating applied", e);
        }
        VexorConfig.setCompatGates(compatGated);

        ModuleRegistry.Side side = FMLEnvironment.dist == Dist.CLIENT
                ? ModuleRegistry.Side.CLIENT : ModuleRegistry.Side.SERVER;
        // Safe mode disables EVERY non-core module (particle-cap and
        // adaptive included) and the registry must say so accurately.
        java.util.Map<String, String> disabled = new java.util.LinkedHashMap<>();
        if (early.safeMode()) {
            for (String id : java.util.List.of("entity-occlusion", "distance-culling",
                    "extra-culling", "small-skips", "particle-cap", "popups-weather",
                    "adaptive", "xp-orb-merge", "immersive-render",
                    "worldgen-queue", "batching", "renderer")) {
                disabled.put(id, "safe mode");
            }
        } else {
            for (String id : early.killedModules()) {
                disabled.put(id, "killed by early config");
            }
            for (String id : compatGated) {
                disabled.putIfAbsent(id, "compat overlap gate");
            }
        }
        registry.initAll(side, disabled);
        profiler.record(Profiler.Section.BOOT, System.nanoTime() - start);
        LOGGER.info(Diagnostics.of(VERSION, early, registry).summaryLine());
        MixinDiagnosticsLog.logSummary("at mod construction; handlers observe as they run");
        if (early.verbose() || VexorConfig.verboseLogging) {
            registry.statuses().forEach(s -> LOGGER.info("module {} {} {}", s.id(), s.state(), s.reason()));
        }
    }

    private void register(String id, ModuleRegistry.Side side, boolean core, Runnable init) {
        registry.register(new ModuleRegistry.VexorModule() {
            public String id() { return id; }
            public ModuleRegistry.Side side() { return side; }
            public boolean core() { return core; }
            public void init() { init.run(); }
        });
    }

    public List<ModuleRegistry.ModuleStatus> moduleStatuses() { return registry.statuses(); }
    public Profiler profiler() { return profiler; }
    public Watchdog watchdog() { return watchdog; }
}
