package com.arzh.vexor;

import com.arzh.vexor.config.EarlyConfig;
import com.arzh.vexor.core.ModuleRegistry;
import com.arzh.vexor.diagnostics.Diagnostics;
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
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * VEXOR M0 Clean Boot. Foundation only: registry, config, diagnostics,
 * profiler and watchdog shells. No optimization features, no mixins,
 * no world data, no compatibility claims.
 */
@Mod(VexorMod.ID)
public final class VexorMod {
    public static final String ID = "vexor";
    public static final String VERSION = "0.0.1-m0";
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec.BooleanValue VERBOSE_LOGGING;
    static {
        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
        VERBOSE_LOGGING = client.comment("Verbose VEXOR boot logging").define("verbose_logging", false);
        CLIENT_SPEC = client.build();
        ModConfigSpec.Builder common = new ModConfigSpec.Builder();
        common.comment("M0 shell only; no gameplay or performance settings yet")
              .define("shell_enabled", true);
        COMMON_SPEC = common.build();
    }

    private final ModuleRegistry registry = new ModuleRegistry();
    private final Profiler profiler = new Profiler();
    private final Watchdog watchdog = new Watchdog(System::currentTimeMillis);

    public VexorMod(IEventBus bus, ModContainer container) {
        long start = System.nanoTime();
        container.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
        container.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC);

        Path earlyFile = FMLPaths.CONFIGDIR.get().resolve("vexor").resolve("early.properties");
        EarlyConfig.Snapshot early = EarlyConfig.load(earlyFile, 1L);

        registry.register(new ModuleRegistry.VexorModule() {
            public String id() { return "core"; }
            public ModuleRegistry.Side side() { return ModuleRegistry.Side.BOTH; }
            public boolean core() { return true; }
            public void init() { /* inert core proves lifecycle */ }
        });

        ModuleRegistry.Side side = FMLEnvironment.dist == Dist.CLIENT
                ? ModuleRegistry.Side.CLIENT : ModuleRegistry.Side.SERVER;
        Set<String> killed = early.safeMode()
                ? Set.of() : early.killedModules();
        registry.initAll(side, killed);
        profiler.record(Profiler.Section.BOOT, System.nanoTime() - start);
        LOGGER.info(Diagnostics.of(VERSION, early, registry).summaryLine());
        if (early.verbose()) {
            registry.statuses().forEach(s -> LOGGER.info("module {} {} {}", s.id(), s.state(), s.reason()));
        }
    }

    public List<ModuleRegistry.ModuleStatus> moduleStatuses() { return registry.statuses(); }
    public Profiler profiler() { return profiler; }
    public Watchdog watchdog() { return watchdog; }
}
