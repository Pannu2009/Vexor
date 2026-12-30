package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_languages;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.dynamiclanguages.DynamicLanguageMap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Remembers which language files fed a load so translations can resolve lazily. */
@Mixin(value = ClientLanguage.class, priority = 2000)
@ClientOnlyMixin
public class ClientLanguageMixin {
    @WrapOperation(method = "loadFrom", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/language/ClientLanguage;appendFrom(Ljava/lang/String;Ljava/util/List;Ljava/util/Map;Ljava/util/Map;)V"))
    private static void dynamicfix$trackSources(String languageName, List<Resource> resources,
                                                  Map<String, String> strings,
                                                  Map<String, Component> components,
                                                  Operation<Void> append,
                                                  @Share("usedResources") LocalRef<List<Resource>> tracked) {
        List<Resource> collected = tracked.get();
        if (collected == null) {
            collected = new ArrayList<>();
            tracked.set(collected);
        }
        collected.addAll(resources);
        append.call(languageName, resources, strings, components);
    }

    @ModifyArg(method = "loadFrom", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/language/ClientLanguage;<init>(Ljava/util/Map;ZLjava/util/Map;)V"),
            index = 0)
    private static Map<String, String> dynamicfix$wrapStorage(Map<String, String> storage,
                                                                @Share("usedResources") LocalRef<List<Resource>> tracked) {
        return DynamicLanguageMap.forVanillaData(storage, Objects.requireNonNullElse(tracked.get(), List.of()));
    }
}
