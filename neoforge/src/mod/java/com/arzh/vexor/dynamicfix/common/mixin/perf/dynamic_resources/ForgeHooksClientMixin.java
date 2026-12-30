package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.neoforge.dynresources.ModelBakeEventHelper;
import com.google.common.base.Stopwatch;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Replays the model-bake events mod by mod. Each mod receives its own event
 * instance backed by a namespaced view of the model registry, delivered in
 * mod order across every event priority, instead of one shared broadcast.
 */
@Mixin(ClientHooks.class)
public class ForgeHooksClientMixin {
    @Redirect(method = "onModifyBakingResult", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/neoforged/fml/ModLoader;postEvent(Lnet/neoforged/bus/api/Event;)V"))
    private static void dynamicfix$dispatchModifyBakingResult(Event event) {
        if (ModLoader.hasErrors()) {
            return;
        }
        ModelEvent.ModifyBakingResult source = (ModelEvent.ModifyBakingResult) event;
        Stopwatch overall = Stopwatch.createStarted();
        Stopwatch ownWork = Stopwatch.createStarted();
        ModelBakeEventHelper helper = new ModelBakeEventHelper(source.getModels());
        ownWork.stop();

        Map<String, Stopwatch> timings = new Object2ObjectOpenHashMap<>();
        timings.put(DynamicFix.MODID, ownWork);
        dynamicfix$dispatchPerMod(helper, timings, registry ->
                new ModelEvent.ModifyBakingResult(registry, source.getTextureGetter(), source.getModelBakery()));

        overall.stop();
        if (overall.elapsed(TimeUnit.SECONDS) >= 1) {
            DynamicFix.LOGGER.warn("Posting dynamic ModelEvent.ModifyBakingResult to mods took {}, breakdown below:", overall);
            timings.entrySet().stream()
                    .filter(entry -> entry.getValue().elapsed(TimeUnit.MILLISECONDS) > 50)
                    .sorted(Comparator.comparing(
                            (Map.Entry<String, Stopwatch> entry) -> entry.getValue().elapsed()).reversed())
                    .forEach(entry -> DynamicFix.LOGGER.warn("    {}: {}", entry.getKey(), entry.getValue()));
        }
    }

    @Redirect(method = "onModelBake", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/neoforged/fml/ModLoader;postEvent(Lnet/neoforged/bus/api/Event;)V"))
    private static void dynamicfix$dispatchBakingCompleted(Event event) {
        if (ModLoader.hasErrors()) {
            return;
        }
        ModelEvent.BakingCompleted source = (ModelEvent.BakingCompleted) event;
        ModelBakeEventHelper helper = new ModelBakeEventHelper(source.getModels());
        dynamicfix$dispatchPerMod(helper, null, registry ->
                new ModelEvent.BakingCompleted(source.getModelManager(), registry, source.getModelBakery()));
    }

    @Unique
    private static void dynamicfix$dispatchPerMod(
            ModelBakeEventHelper helper, Map<String, Stopwatch> timings,
            Function<Map<ModelResourceLocation, BakedModel>, Event> eventFactory) {
        List<ModContainer> mods = ModList.get().getSortedMods();
        List<Event> perModEvents = new ArrayList<>(mods.size());
        for (ModContainer mod : mods) {
            perModEvents.add(eventFactory.apply(helper.wrapRegistry(mod.getModId())));
        }
        Method acceptEvent = ObfuscationReflectionHelper.findMethod(
                ModContainer.class, "acceptEvent", EventPriority.class, Event.class);
        for (EventPriority phase : EventPriority.values()) {
            for (int i = 0; i < mods.size(); i++) {
                ModContainer mod = mods.get(i);
                Stopwatch timer = timings == null ? null
                        : timings.computeIfAbsent(mod.getModId(), id -> Stopwatch.createUnstarted());
                if (timer != null) {
                    timer.start();
                }
                try {
                    acceptEvent.invoke(mod, phase, perModEvents.get(i));
                } catch (ReflectiveOperationException failure) {
                    failure.printStackTrace();
                }
                if (timer != null) {
                    timer.stop();
                }
            }
        }
    }
}
