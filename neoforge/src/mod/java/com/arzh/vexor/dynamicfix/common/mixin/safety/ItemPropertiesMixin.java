package com.arzh.vexor.dynamicfix.common.mixin.safety;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import java.util.Collections;
import java.util.Map;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mods register item properties from parallel loading threads; wrapping both
 * registries in synchronised maps keeps those registrations from racing.
 * Runs early (low priority) so the wrappers are in place first.
 */
@Mixin(value = ItemProperties.class, priority = 700)
@ClientOnlyMixin
public class ItemPropertiesMixin {
    @Shadow
    @Final
    @Mutable
    private static Map<ResourceLocation, ItemPropertyFunction> GENERIC_PROPERTIES;

    @Shadow
    @Final
    @Mutable
    private static Map<Item, Map<ResourceLocation, ItemPropertyFunction>> PROPERTIES;

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void dynamicfix$synchroniseRegistries(CallbackInfo ci) {
        GENERIC_PROPERTIES = Collections.synchronizedMap(GENERIC_PROPERTIES);
        PROPERTIES = Collections.synchronizedMap(PROPERTIES);
    }
}
