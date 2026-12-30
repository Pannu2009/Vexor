package com.arzh.vexor.dynamicfix.common.mixin.feature.registry_event_progress;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.event.IModBusEvent;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforge.registries.GameData;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Drives register events phase by phase instead of in one opaque dispatch, so
 * the loading screen can show one progress bar per registry per priority
 * phase, labelled with the mod currently registering. Nothing is posted when
 * loading has already failed.
 */
@Mixin(value = GameData.class, remap = false)
@ClientOnlyMixin
public class GameDataMixin {

    @Redirect(method = "postRegisterEvents",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/fml/ModLoader;postEventWrapContainerInModOrder(Lnet/neoforged/bus/api/Event;)V"))
    private static <T extends Event & IModBusEvent> void vexor$postWithProgress(T event) {
        if (ModLoader.hasErrors()) {
            return;
        }
        String registryName = ((RegisterEvent) event).getRegistryKey().location().toString();
        ModList mods = ModList.get();
        for (EventPriority phase : EventPriority.values()) {
            var bar = StartupNotificationManager.prependProgressBar(registryName, mods.size());
            try {
                mods.forEachModInOrder(container -> {
                    ModLoadingContext.get().setActiveContainer(container);
                    bar.label(bar.name() + " - " + container.getModInfo().getDisplayName());
                    bar.increment();
                    container.acceptEvent(phase, event);
                    ModLoadingContext.get().setActiveContainer(null);
                });
            } finally {
                bar.complete();
            }
        }
    }
}
