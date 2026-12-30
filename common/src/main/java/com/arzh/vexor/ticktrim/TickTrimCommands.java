package com.arzh.vexor.ticktrim;

import com.arzh.vexor.ticktrim.config.TickTrimConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;

/**
 * The /io admin command: stats report plus live config editing.
 * Requires permission level 4; replies go to the executing player.
 */
public final class TickTrimCommands {

    private TickTrimCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("io")
                .requires(source -> source.hasPermission(4))
                .then(Commands.literal("report").executes(TickTrimCommands::report))
                .then(Commands.literal("config")
                        .then(Commands.literal("preset")
                                .then(preset("performance", 0.5f))
                                .then(preset("default", 1.0f))
                                .then(preset("quality", 2.0f)))
                        .then(toggle("enableEntities", v -> TickTrimConfig.get().enableEntities = v))
                        .then(toggle("enableBlockEntities", v -> TickTrimConfig.get().enableBlockEntities = v))
                        .then(toggle("optimizeForceLoadedChunks", v -> TickTrimConfig.get().optimizeForceLoadedChunks = v))
                        .then(toggle("enableDistanceCulling", v -> TickTrimConfig.get().enableDistanceCulling = v))
                        .then(toggle("enableTrackingCulling", v -> TickTrimConfig.get().enableTrackingCulling = v))
                        .then(toggle("enableViewportCulling", v -> TickTrimConfig.get().enableViewportCulling = v))
                        .then(toggle("enabledStress", v -> TickTrimConfig.get().stressedThreshold =
                                v ? new TickTrimConfig().stressedThreshold : 0))
                        .then(rule("blacklist", false, TickTrimConfig::toggleEntityRule))
                        .then(rule("whitelist", true, TickTrimConfig::toggleEntityRule))
                        .then(rule("blacklistBlockEntity", false, TickTrimConfig::toggleBlockEntityRule))
                        .then(rule("whitelistBlockEntity", true, TickTrimConfig::toggleBlockEntityRule))
                        .then(Commands.literal("reload").executes(context -> {
                            TickTrimConfig.get().reload();
                            reply(context, "Config reloaded!");
                            return 0;
                        }))));
    }

    private static int report(CommandContext<CommandSourceStack> context) {
        StringBuilder out = new StringBuilder("§l§a[vexor Report]§r\n");
        TickGate.INSTANCE.allStates().forEach((dimension, state) -> {
            if (state.entityCount() > 0) {
                out.append("%s: %s\n".formatted(dimension.getPath(), state.describe()));
            }
        });
        reply(context, out.toString());
        return 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> preset(String name, float quality) {
        return Commands.literal(name).executes(context -> {
            TickTrimConfig defaults = new TickTrimConfig();
            TickTrimConfig config = TickTrimConfig.get();
            config.minDistance = (int) (defaults.minDistance * quality);
            config.blocksPerLevel = (int) (defaults.blocksPerLevel * quality);
            config.blocksPerLevelDistanceCulled = (int) (defaults.blocksPerLevelDistanceCulled * quality);
            config.blocksPerLevelTrackingCulled = (int) (defaults.blocksPerLevelTrackingCulled * quality);
            config.blocksPerLevelViewportCulled = (int) (defaults.blocksPerLevelViewportCulled * quality);
            config.maxLevel = (int) (defaults.maxLevel / quality);
            config.save();
            return 0;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, Consumer<Boolean> apply) {
        return Commands.literal(name)
                .then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            apply.accept(BoolArgumentType.getBool(context, "enabled"));
                            TickGate.INSTANCE.reset();
                            TickTrimConfig.get().save();
                            reply(context, "Config updated!");
                            return 0;
                        }));
    }

    private interface RuleToggle {
        boolean toggle(TickTrimConfig config, String id, boolean throttle);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> rule(
            String name, boolean throttle, RuleToggle action) {
        return Commands.literal(name)
                .then(Commands.argument("id", StringArgumentType.greedyString())
                        .executes(context -> {
                            String id = StringArgumentType.getString(context, "id");
                            TickTrimConfig config = TickTrimConfig.get();
                            boolean added = action.toggle(config, id, throttle);
                            config.save();
                            reply(context, added
                                    ? "Added %s to %s!".formatted(id, name)
                                    : "Removed %s from %s!".formatted(id, name));
                            return 0;
                        }));
    }

    private static void reply(CommandContext<CommandSourceStack> context, String message) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player != null) {
            player.sendSystemMessage(Component.literal(message));
        }
    }
}
