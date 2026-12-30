package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_mojang_registries;

import com.arzh.vexor.dynamicfix.annotation.IgnoreOutsideDev;
import com.arzh.vexor.dynamicfix.registry.LifecycleMap;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Registration info is only needed while a registry is being populated.
 * Swapping in a lifecycle-aware map lets that bookkeeping be dropped once
 * registration is over. Development environments keep the stock map.
 */
@Mixin(MappedRegistry.class)
@IgnoreOutsideDev
public abstract class MappedRegistryMixin<T> {

    @Shadow
    @Final
    @Mutable
    private Map<ResourceKey<T>, RegistrationInfo> registrationInfos;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$useLifecycleMap(CallbackInfo ci) {
        this.registrationInfos = new LifecycleMap<>();
    }
}
