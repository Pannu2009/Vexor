package com.arzh.vexor.dynamicfix.common.mixin.perf.attribute_supplier_dedup;

import com.arzh.vexor.dynamicfix.entity.AttributeInstanceTemplates;
import com.arzh.vexor.dynamicfix.neoforge.init.DynamicFixForge;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Interns attribute instances while suppliers are being built during mod
 * registration, so identical instances are shared instead of duplicated.
 * Once registry events have fired the interning cost is no longer worth it.
 */
@Mixin(AttributeSupplier.Builder.class)
public class AttributeSupplierBuilderMixin {
    @Shadow
    @Final
    private Map<Holder<Attribute>, AttributeInstance> builder;

    @Inject(method = "build",
            at = @At(value = "NEW",
                    target = "(Ljava/util/Map;)Lnet/minecraft/world/entity/ai/attributes/AttributeSupplier;"))
    private void dynamicfix$internInstancesBeforeBuild(CallbackInfoReturnable<AttributeSupplier> cir) {
        if (DynamicFixForge.registryEventsFired) {
            return;
        }
        builder.replaceAll((attribute, instance) -> AttributeInstanceTemplates.intern(instance));
    }
}
