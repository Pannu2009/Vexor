package com.arzh.vexor.feature.ui;

import com.arzh.vexor.VexorMod;
import com.arzh.vexor.config.VexorConfig;
import com.arzh.vexor.diagnostics.MixinDiagnostics;
import com.arzh.vexor.feature.adaptive.AdaptiveEngine;
import com.arzh.vexor.feature.adaptive.AdaptiveLogic;
import com.arzh.vexor.feature.adaptive.PresetLogic;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * Client commands: {@code /vexor diagnostics} (version, safe-mode/compat
 * gates, mixin observed vs not-yet-observed) and
 * {@code /vexor adaptive analyse|fastest|balanced|bestvideo|confirm|undo}.
 * Adaptive picks only stage a diff; confirm applies, undo restores.
 */
public final class VexorClientCommands {
    private VexorClientCommands() {}

    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vexor")
                .then(Commands.literal("diagnostics").executes(ctx -> {
                    send(ctx, "VEXOR " + VexorMod.VERSION
                            + " compat-gated modules: " + VexorConfig.compatGatedModules());
                    send(ctx, MixinDiagnostics.summaryLine()
                            + " (not-yet-observed = handler has not run yet, "
                            + "not proven broken)");
                    return 1;
                }))
                .then(Commands.literal("adaptive")
                        .then(Commands.literal("analyse").executes(ctx -> {
                            AdaptiveEngine.analyse().summaryLines()
                                    .forEach(line -> send(ctx, line));
                            return 1;
                        }))
                        .then(Commands.literal("fastest").executes(ctx ->
                                stage(ctx, PresetLogic.Preset.BEST_FPS)))
                        .then(Commands.literal("balanced").executes(ctx ->
                                stage(ctx, PresetLogic.Preset.BALANCED)))
                        .then(Commands.literal("bestvideo").executes(ctx ->
                                stage(ctx, PresetLogic.Preset.BEST_LOOK)))
                        .then(Commands.literal("confirm").executes(ctx -> {
                            AdaptiveEngine.confirm().forEach(line -> send(ctx, line));
                            return 1;
                        }))
                        .then(Commands.literal("undo").executes(ctx -> {
                            AdaptiveEngine.undo().forEach(line -> send(ctx, line));
                            return 1;
                        }))));
    }

    private static int stage(com.mojang.brigadier.context.CommandContext<
            net.minecraft.commands.CommandSourceStack> ctx, PresetLogic.Preset preset) {
        if (AdaptiveEngine.lastAnalysis() == null) {
            AdaptiveEngine.analyse().summaryLines().forEach(line -> send(ctx, line));
        }
        List<AdaptiveLogic.Change> diff = AdaptiveEngine.stage(preset);
        if (diff.isEmpty()) {
            send(ctx, preset.displayName()
                    + " already matches your current VEXOR settings; nothing to apply.");
        } else {
            send(ctx, preset.displayName() + " would change:");
            diff.forEach(c -> send(ctx, "  " + c.line()));
            send(ctx, "Run /vexor adaptive confirm to apply, or pick another preset. "
                    + "Nothing has changed yet.");
        }
        return 1;
    }

    private static void send(com.mojang.brigadier.context.CommandContext<
            net.minecraft.commands.CommandSourceStack> ctx, String line) {
        ctx.getSource().sendSuccess(() -> Component.literal(line), false);
    }
}
