package com.arzh.vexor.dynamicfix.platform.neoforge;

import com.arzh.vexor.dynamicfix.api.constants.IntegrationConstants;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import com.arzh.vexor.dynamicfix.neoforge.init.DynamicFixForge;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.TracingPrintStream;
import net.neoforged.fml.loading.moddiscovery.ModInfo;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** NeoForge answers to the platform questions the common code asks. */
public class DynamicFixPlatformHooksImpl implements DynamicFixPlatformHooks {
    private static final String VERSION = Optional.ofNullable(
            DynamicFixMixinPlugin.class.getPackage().getImplementationVersion())
            .orElse("[unknown]");

    private static Multimap<String, String> customModOptions;

    @Override
    public boolean isClient() {
        return FMLLoader.getDist() == Dist.CLIENT;
    }

    @Override
    public boolean isDedicatedServer() {
        return FMLLoader.getDist().isDedicatedServer();
    }

    @Override
    public String getVersionString() {
        return VERSION;
    }

    @Override
    public boolean modPresent(String modId) {
        return FMLLoader.getLoadingModList().getModFileById(modId) != null;
    }

    @Override
    public boolean isDevEnv() {
        return !FMLLoader.isProduction();
    }

    @Override
    public MinecraftServer getCurrentServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }

    @Override
    public boolean isEarlyLoadingNormally() {
        return LoadingModList.get().getModLoadingIssues().stream()
                .noneMatch(issue -> issue.severity() == ModLoadingIssue.Severity.ERROR);
    }

    @Override
    public boolean isLoadingNormally() {
        return isEarlyLoadingNormally() && !ModLoader.hasErrors();
    }

    @Override
    public Path getGameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public void sendPacket(ServerPlayer player, CustomPacketPayload packet) {
        PacketDistributor.sendToPlayer(player, packet);
    }

    @Override
    public void injectPlatformSpecificHacks() {
        boolean traceStdStreams = DynamicFixMixinPlugin.instance
                .isOptionEnabled("feature.log_stdout_in_log_files.PrintStreamReplacement");
        if (traceStdStreams) {
            System.setOut(new TracingPrintStream(LoggerFactory.getLogger("STDOUT"), System.out));
            System.setErr(new TracingPrintStream(LoggerFactory.getLogger("STDERR"), System.err));
        }
    }

    @Override
    public void applyASMTransformers(String mixinClassName, ClassNode targetClass) {
        // No NeoForge-specific ASM transforms.
    }

    @Override
    public void onServerCommandRegister(Consumer<CommandDispatcher<CommandSourceStack>> handler) {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                handler.accept(event.getDispatcher()));
    }

    @Override
    public Multimap<String, String> getCustomModOptions() {
        if (customModOptions == null) {
            customModOptions = ArrayListMultimap.create();
            for (ModInfo mod : LoadingModList.get().getMods()) {
                mod.getConfigElement(IntegrationConstants.INTEGRATIONS_KEY)
                        .ifPresent(this::collectStringPairs);
            }
        }
        return customModOptions;
    }

    private void collectStringPairs(Object optionsObject) {
        if (!(optionsObject instanceof Map<?, ?> options)) {
            return;
        }
        options.forEach((key, value) -> {
            if (key instanceof String name && value instanceof String setting) {
                customModOptions.put(name, setting);
            }
        });
    }

    @Override
    public void onLaunchComplete() {
        DynamicFixForge.launchDone = true;
    }

    @Override
    public String getPlatformName() {
        return "Forge";
    }
}
