package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_mojang_registries;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** The vanilla registry lookup never changes, so build it once and hand out the same instance. */
@Mixin(VanillaRegistries.class)
public class VanillaRegistriesMixin {
    @Unique
    private static HolderLookup.Provider dynamicfix$cachedLookup;

    @WrapMethod(method = "createLookup")
    private static HolderLookup.Provider dynamicfix$reuseLookup(Operation<HolderLookup.Provider> original) {
        synchronized (VanillaRegistries.class) {
            if (dynamicfix$cachedLookup == null) {
                dynamicfix$cachedLookup = original.call();
            }
            return dynamicfix$cachedLookup;
        }
    }
}
