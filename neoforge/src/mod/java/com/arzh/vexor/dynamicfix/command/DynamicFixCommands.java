package com.arzh.vexor.dynamicfix.command;

import com.arzh.vexor.dynamicfix.duck.IProfilingServerFunctionManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import static net.minecraft.commands.Commands.literal;

/** Registers the diagnostic command tree for function profiling. */
public class DynamicFixCommands {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("dynamicfix")
                .then(literal("mcfunctions")
                        .requires(source -> source.hasPermission(3))
                        .executes(DynamicFixCommands::reportFunctionTimings)));
    }

    private static int reportFunctionTimings(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerLevel level = source.getLevel();
        if (level == null) {
            source.sendFailure(Component.literal("Couldn't find server level"));
            return 0;
        }
        if (!(level.getServer().getFunctions() instanceof IProfilingServerFunctionManager profiler)) {
            source.sendFailure(Component.literal("vexor mcfunction profiling is not enabled on this server."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("mcfunction runtime breakdown:"), false);
        for (String line : profiler.dynamicfix$getProfilingResults().split("\n")) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
}
