package com.arzh.vexor.dynamicfix.common.mixin.perf.faster_item_rendering;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.render.FastItemRenderType;
import com.arzh.vexor.dynamicfix.render.RenderState;
import com.arzh.vexor.dynamicfix.render.SimpleItemModelView;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Substitutes a lightweight model view for plain items and blocks drawn in
 * the GUI, where the full model machinery is unnecessary.
 */
@Mixin(value = ItemRenderer.class, priority = 600)
@ClientOnlyMixin
public abstract class ItemRendererMixin {

    @Unique
    private ItemDisplayContext dynamicfix$activeContext;

    @Unique
    private final SimpleItemModelView dynamicfix$reusableView = new SimpleItemModelView();

    @Inject(method = "render", at = @At("HEAD"))
    private void dynamicfix$rememberContext(ItemStack stack, ItemDisplayContext context, boolean leftHand,
                                            PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                                            int packedOverlay, BakedModel model, CallbackInfo ci) {
        this.dynamicfix$activeContext = context;
    }

    @ModifyArg(method = "render",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"),
            index = 0)
    private BakedModel dynamicfix$swapInFastView(BakedModel model, ItemStack stack, int packedLight,
                                                 int packedOverlay, PoseStack poseStack, VertexConsumer consumer,
                                                 @Local(ordinal = 0) BakedModel originalModel) {
        // A composite model may hand us a simple child; only fast-path when the
        // model the caller started with was simple as well.
        boolean eligible = (originalModel == null || originalModel.getClass() == SimpleBakedModel.class)
                && !RenderState.IS_RENDERING_LEVEL
                && !stack.isEmpty()
                && model.getClass() == SimpleBakedModel.class
                && this.dynamicfix$activeContext == ItemDisplayContext.GUI;
        if (!eligible) {
            return model;
        }
        ItemTransform guiTransform = model.getTransforms().gui;
        FastItemRenderType kind;
        if (guiTransform == ItemTransform.NO_TRANSFORM) {
            kind = FastItemRenderType.SIMPLE_ITEM;
        } else if (stack.getItem() instanceof BlockItem && dynamicfix$hasBlockGuiRotation(guiTransform)) {
            kind = FastItemRenderType.SIMPLE_BLOCK;
        } else {
            return model;
        }
        this.dynamicfix$reusableView.setItem(model);
        this.dynamicfix$reusableView.setType(kind);
        return this.dynamicfix$reusableView;
    }

    @Unique
    private boolean dynamicfix$hasBlockGuiRotation(ItemTransform transform) {
        return transform.rotation.x() == 30f
                && transform.rotation.y() == 225f
                && transform.rotation.z() == 0f;
    }
}
