package com.arzh.vexor.swiftdraw.injection.mixins.hud_batching;

import com.arzh.vexor.swiftdraw.feature.batching.HudBatchingBufferSource;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer {

    @WrapMethod(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V")
    private void swiftdraw$markItemRender(ItemStack stack, ItemDisplayContext context, boolean leftHanded, PoseStack pose, MultiBufferSource buffers, int light, int overlay, BakedModel model, Operation<Void> original) {
        HudBatchingBufferSource hud = buffers instanceof HudBatchingBufferSource h ? h : null;
        if (hud != null) {
            hud.setRenderingItem(true);
        }
        try {
            original.call(stack, context, leftHanded, pose, buffers, light, overlay, model);
        } finally {
            if (hud != null) {
                hud.setRenderingItem(false);
            }
        }
    }
}
