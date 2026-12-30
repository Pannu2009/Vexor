package com.arzh.vexor.dynamicfix.common.mixin.perf.attribute_supplier_dedup;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Swaps the supplier's instance table for a compact open-hash map. Suppliers
 * are numerous and small, so the leaner map saves meaningful memory.
 */
@Mixin(AttributeSupplier.class)
public class AttributeSupplierMixin {

    @Shadow
    @Final
    @Mutable
    private Map<Holder<Attribute>, AttributeInstance> instances;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vexor$compactInstanceMap(Map<Holder<Attribute>, AttributeInstance> supplied, CallbackInfo ci) {
        if (!(this.instances instanceof Object2ObjectOpenHashMap)) {
            this.instances = new Object2ObjectOpenHashMap<>(this.instances);
        }
    }
}
