package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import com.arzh.vexor.dynamicfix.util.NamedPreparableResourceListener;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ProfiledReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Makes profiled reload output readable: plain listeners are wrapped so they
 * report a useful name (loader-provided wrappers already do, so they pass
 * through), and the finished timings are ordered slowest-first by combined
 * preparation plus reload time.
 */
@Mixin(ProfiledReloadInstance.class)
public class ProfiledReloadInstanceMixin {
    private static final List<String> LOADER_PREFIXES =
            List.of("net.minecraftforge.", "net.neoforged.", "net.fabricmc.");

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static List<PreparableReloadListener> vexor$nameListeners(List<PreparableReloadListener> listeners) {
        List<PreparableReloadListener> named = new ArrayList<>(listeners.size());
        for (PreparableReloadListener listener : listeners) {
            String className = listener.getClass().getName();
            boolean loaderProvided = LOADER_PREFIXES.stream().anyMatch(className::startsWith);
            named.add(loaderProvided ? listener : new NamedPreparableResourceListener(listener));
        }
        return named;
    }

    @ModifyVariable(method = "finish", ordinal = 0, argsOnly = true, at = @At("HEAD"))
    private List<ProfiledReloadInstance.State> vexor$slowestFirst(List<ProfiledReloadInstance.State> states) {
        List<ProfiledReloadInstance.State> ordered = new ArrayList<>(states);
        ordered.sort(Comparator.comparingLong(
                (ProfiledReloadInstance.State state) -> state.preparationNanos.get() + state.reloadNanos.get())
                .reversed());
        return ordered;
    }
}
