package com.arzh.vexor.dynamicfix.common.mixin.feature.mcfunction_profiling;

import com.arzh.vexor.dynamicfix.duck.IProfilingServerFunctionManager;
import com.google.common.base.Stopwatch;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Times every function in the tick tag individually. Timers are zeroed at the
 * start of each tag run, only tick-tag functions are timed, entries that
 * recorded no time are dropped afterwards, and the report lists the slowest
 * functions first.
 */
@Mixin(ServerFunctionManager.class)
public class ServerFunctionManagerMixin implements IProfilingServerFunctionManager {
    @Shadow
    @Final
    private static ResourceLocation TICK_FUNCTION_TAG;

    private final Map<ResourceLocation, Stopwatch> vexor$timers = new HashMap<>();

    @Inject(method = "executeTagFunctions", at = @At("HEAD"))
    private void vexor$zeroTimers(Collection<CommandFunction<CommandSourceStack>> functions,
                                  ResourceLocation tag, CallbackInfo ci) {
        vexor$timers.values().forEach(Stopwatch::reset);
    }

    @Inject(method = "executeTagFunctions",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/ServerFunctionManager;execute(Lnet/minecraft/commands/functions/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;)V"))
    private void vexor$beginTiming(Collection<CommandFunction<CommandSourceStack>> functions,
                                   ResourceLocation tag, CallbackInfo ci,
                                   @Local(ordinal = 0) CommandFunction<CommandSourceStack> function,
                                   @Share("stopwatch") LocalRef<Stopwatch> active) {
        Stopwatch timer = null;
        if (tag == TICK_FUNCTION_TAG) {
            timer = vexor$timers.computeIfAbsent(function.id(), id -> Stopwatch.createUnstarted());
            timer.start();
        }
        active.set(timer);
    }

    @Inject(method = "executeTagFunctions",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/ServerFunctionManager;execute(Lnet/minecraft/commands/functions/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;)V",
                    shift = At.Shift.AFTER))
    private void vexor$endTiming(Collection<CommandFunction<CommandSourceStack>> functions,
                                 ResourceLocation tag, CallbackInfo ci,
                                 @Share("stopwatch") LocalRef<Stopwatch> active) {
        Stopwatch timer = active.get();
        if (timer != null && timer.isRunning()) {
            timer.stop();
        }
    }

    @Inject(method = "executeTagFunctions", at = @At("RETURN"))
    private void vexor$dropIdleTimers(Collection<CommandFunction<CommandSourceStack>> functions,
                                      ResourceLocation tag, CallbackInfo ci) {
        vexor$timers.entrySet().removeIf(entry -> entry.getValue().elapsed().isZero());
    }

    @Override
    public String dynamicfix$getProfilingResults() {
        return vexor$timers.entrySet().stream()
                .sorted(Comparator.comparing(
                        (Map.Entry<ResourceLocation, Stopwatch> entry) -> entry.getValue().elapsed(),
                        Comparator.reverseOrder()))
                .map(entry -> entry.getKey() + " - " + entry.getValue() + "\n")
                .collect(Collectors.joining());
    }
}
