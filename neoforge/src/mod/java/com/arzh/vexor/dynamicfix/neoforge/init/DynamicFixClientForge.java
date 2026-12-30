package com.arzh.vexor.dynamicfix.neoforge.init;

import com.arzh.vexor.dynamicfix.DynamicFixClient;
import com.arzh.vexor.dynamicfix.screen.DynamicFixConfigScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * NeoForge client entry point: creates the shared client state, registers
 * the config keybind, and forwards client events to it. The config screen is
 * reached through the keybind rather than a config-screen factory, since the
 * host mod already registers its own screen.
 */
public class DynamicFixClientForge {

    private static DynamicFixClient sharedClient;

    private KeyMapping configKey;

    private static final List<String> BRANDING_LINES = new ArrayList<>();

    public DynamicFixClientForge(ModContainer modContainer, IEventBus modBus) {
        sharedClient = new DynamicFixClient();
        modBus.addListener(this::registerKeybind);
        modBus.addListener(this::onClientSetup);
    }

    private void registerKeybind(RegisterKeyMappingsEvent event) {
        this.configKey = new KeyMapping("key.vexor.fixes.config", KeyConflictContext.UNIVERSAL,
                InputConstants.UNKNOWN, "key.vexor.fixes");
        event.register(this.configKey);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        if (false) {
            event.enqueueWork(() ->
                    ModLoader.addLoadingIssue(ModLoadingIssue.warning("vexor.fixes.connectedness_dynresoruces")));
        }
    }

    @SubscribeEvent
    public void onConfigKey(ClientTickEvent.Pre event) {
        Minecraft client = Minecraft.getInstance();
        if (this.configKey != null && this.configKey.consumeClick()) {
            client.setScreen(new DynamicFixConfigScreen(client.screen));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRenderOverlay(CustomizeGuiOverlayEvent.DebugText event) {
        Minecraft client = Minecraft.getInstance();
        if (sharedClient.brandingString == null || !client.getDebugOverlay().showDebugScreen()) {
            return;
        }
        if (BRANDING_LINES.isEmpty()) {
            BRANDING_LINES.add("");
            BRANDING_LINES.add(sharedClient.brandingString);
        }
        List<String> rightSide = event.getRight();
        int blanksSeen = 0;
        int insertAt = 0;
        while (insertAt < rightSide.size()) {
            String line = rightSide.get(insertAt);
            if (line == null || line.isEmpty()) {
                blanksSeen++;
            }
            if (blanksSeen == 3) {
                break;
            }
            insertAt++;
        }
        rightSide.addAll(insertAt, BRANDING_LINES);
    }

    @SubscribeEvent
    public void onDisconnect(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            return;
        }
        DebugScreenOverlay overlay = Minecraft.getInstance().getDebugOverlay();
        Minecraft.getInstance().tell(overlay::clearChunkCache);
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartedEvent event) {
        sharedClient.onServerStarted(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderTickEnd(RenderFrameEvent.Post event) {
        sharedClient.onRenderTickEnd();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRecipes(RecipesUpdatedEvent event) {
        sharedClient.onRecipesUpdated();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onTags(TagsUpdatedEvent event) {
        sharedClient.onTagsUpdated();
    }
}
