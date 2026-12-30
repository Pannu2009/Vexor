package com.arzh.vexor.dynamicfix.neoforge.init;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.duck.suspend_integrated_server_during_load.IDeferrableIntegratedServer;
import com.arzh.vexor.dynamicfix.neoforge.DynamicFixConfig;
import com.arzh.vexor.dynamicfix.neoforge.packet.ClientLoadFinishedPayload;
import com.arzh.vexor.dynamicfix.neoforge.packet.SmartIngredientSyncPayload;
import com.google.common.collect.ImmutableList;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/** NeoForge-side wiring: config, payloads, lifecycle listeners. */
public class DynamicFixForge {
    private static final List<Pair<List<String>, String>> PERF_MOD_WARNINGS = ImmutableList.of(
            Pair.of(ImmutableList.of("ferritecore", "vexor"), "vexor.fixes.no_memory_part"));

    private static DynamicFix commonMod;
    public static boolean launchDone = false;
    public static boolean registryEventsFired = false;

    /** Call once from the Vexor mod constructor; there is no separate mod entry. */
    public static void init(ModContainer modContainer, IEventBus modBus) {
        new DynamicFixForge(modContainer, modBus);
    }

    public DynamicFixForge(ModContainer modContainer, IEventBus modBus) {
        commonMod = new DynamicFix();
        NeoForge.EVENT_BUS.register(this);
        modBus.addListener(this::commonSetup);
        modBus.addListener(this::registerItems);
        modBus.addListener(this::registerNetworkChannel);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            NeoForge.EVENT_BUS.register(new DynamicFixClientForge(modContainer, modBus));
        }
        modContainer.registerConfig(ModConfig.Type.COMMON, DynamicFixConfig.COMMON_CONFIG);
    }

    private void registerItems(RegisterEvent event) {
        if (!Boolean.getBoolean("vexor.fixes.largeRegistryTest")) {
            return;
        }
        event.register(Registries.ITEM, helper -> {
            Item.Properties properties = new Item.Properties();
            for (int i = 0; i < 1000000; i++) {
                helper.register(ResourceLocation.fromNamespaceAndPath("dynamicfix", "item_" + i),
                        new Item(properties));
            }
        });
    }

    public void commonSetup(FMLCommonSetupEvent event) {
        if (DynamicFixMixinPlugin.instance.isOptionEnabled("feature.warn_missing_perf_mods.Warnings")) {
            event.enqueueWork(this::warnAboutMissingPerfMods);
        }
        event.enqueueWork(DynamicFix::runAuditIfRequested);
    }

    private void warnAboutMissingPerfMods() {
        boolean warned = false;
        for (Pair<List<String>, String> warning : PERF_MOD_WARNINGS) {
            boolean present = !FMLLoader.isProduction()
                    || warning.getLeft().stream().anyMatch(name -> ModList.get().isLoaded(name));
            if (!present) {
                warned = true;
                ModLoader.addLoadingIssue(ModLoadingIssue.warning(warning.getRight()));
            }
        }
        if (warned) {
            ModLoader.addLoadingIssue(ModLoadingIssue.warning("vexor.fixes.perf_mod_warning"));
        }
    }

    private void registerNetworkChannel(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").executesOn(HandlerThread.MAIN).optional();
        if (DynamicFixMixinPlugin.instance.isOptionEnabled("perf.smart_ingredient_sync.Channel")) {
            registrar.playToClient(SmartIngredientSyncPayload.TYPE,
                    SmartIngredientSyncPayload.STREAM_CODEC, (payload, context) -> {
                    });
        }
        registrar.playToClient(ClientLoadFinishedPayload.TYPE,
                ClientLoadFinishedPayload.STREAM_CODEC, (payload, context) ->
                        context.enqueueWork(() -> {
                            Minecraft minecraft = Minecraft.getInstance();
                            if (minecraft.hasSingleplayerServer()) {
                                ((IDeferrableIntegratedServer) minecraft.getSingleplayerServer())
                                        .dynamicfix$markClientLoadFinished();
                            }
                        }));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onServerDead(ServerStoppedEvent event) {
        commonMod.onServerDead(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onServerStarted(ServerStartedEvent event) {
        commonMod.onServerStarted();
    }
}
