package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.renderer.ItemModelShaper;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Default item model registrations are pointless when models load on demand,
 * so the constructor's registration calls are swallowed.
 */
@Mixin(ItemRenderer.class)
@ClientOnlyMixin
public class ItemRendererMixin {

    @Redirect(method = "<init>",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemModelShaper;register(Lnet/minecraft/world/item/Item;Lnet/minecraft/client/resources/model/ModelResourceLocation;)V"))
    private void dynamicfix$skipRegistration(ItemModelShaper shaper, Item item, ModelResourceLocation location) {
        // Intentionally empty: dynamic resources resolve the model when needed.
    }
}
