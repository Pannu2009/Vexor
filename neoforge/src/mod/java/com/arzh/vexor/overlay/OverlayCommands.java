package com.arzh.vexor.overlay;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.mojang.brigadier.Command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;


public final class OverlayCommands {

    private OverlayCommands() {
    }

    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vexor")
                .then(Commands.literal("overlay")
                        .executes(ctx -> overlay(ctx.getSource(), null))
                        .then(Commands.literal("toggle")
                                .executes(ctx -> overlay(ctx.getSource(), null)))
                        .then(Commands.literal("on")
                                .executes(ctx -> overlay(ctx.getSource(), true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> overlay(ctx.getSource(), false)))
                        .then(Commands.literal("status")
                                .executes(ctx -> overlayStatus(ctx.getSource())))));
    }

    private static int overlay(CommandSourceStack source, Boolean target) {
        ChronicExtraOptions options = ChronicExtraOptions.get();
        if (options.overlay == null) {
            options.overlay = new ChronicExtraOptions.OverlaySettings();
        }
        boolean next = target != null ? target : !options.overlay.enabled;
        options.overlay.enabled = next;
        options.save();
        source.sendSuccess(() -> Component.literal(
                "[vexor] Overlay " + (next ? "on" : "off")
                        + " (FPS/avg/min"
                        + (options.overlay.showCpu ? ", CPU" : "")
                        + (options.overlay.showMemory ? ", memory" : "")
                        + ")."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int overlayStatus(CommandSourceStack source) {
        ChronicExtraOptions.OverlaySettings settings = VexorOverlay.settings();
        ChronicExtraOptions.OverlaySettings.Corner corner = settings.corner != null
                ? settings.corner : ChronicExtraOptions.OverlaySettings.Corner.TOP_RIGHT;
        String text = "[vexor] Overlay " + (settings.enabled ? "on" : "off")
                + ", corner " + corner.name().toLowerCase().replace('_', ' ')
                + ", size " + settings.scalePercent + "%"
                + ", CPU " + (settings.showCpu ? "shown" : "hidden")
                + ", memory " + (settings.showMemory ? "shown" : "hidden") + ".";
        source.sendSuccess(() -> Component.literal(text), false);
        return Command.SINGLE_SUCCESS;
    }
}
