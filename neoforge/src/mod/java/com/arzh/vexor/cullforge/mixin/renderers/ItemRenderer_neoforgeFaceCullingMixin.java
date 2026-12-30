package com.arzh.vexor.cullforge.mixin.renderers;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.states.ItemRendererStates;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import com.arzh.vexor.cullforge.utils.DirectionUtils;
import com.arzh.vexor.cullforge.utils.TransformationUtils;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemRenderer.class, priority = 1100)
public class ItemRenderer_neoforgeFaceCullingMixin {

    @WrapOperation(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/client/ClientHooks;handleCameraTransforms("
                            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/resources/model/BakedModel;"
                            + "Lnet/minecraft/world/item/ItemDisplayContext;Z)"
                            + "Lnet/minecraft/client/resources/model/BakedModel;"
            )
    )
    private BakedModel cullforge$captureTransform(PoseStack poseStack, BakedModel model,
                                                  ItemDisplayContext context, boolean leftHand,
                                                  Operation<BakedModel> original,
                                                  @Share("transformation") LocalRef<ItemTransform> captured) {
        ItemTransform transform = model.getTransforms().getTransform(context);
        if (ItemRendererStates.ITEM_FRAME != null) {
            captured.set(transform);
        }
        return original.call(poseStack, model, context, leftHand);
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists("
                            + "Lnet/minecraft/client/resources/model/BakedModel;"
                            + "Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"
            )
    )
    private void cullforge$chooseFaces(ItemStack stack, ItemDisplayContext context, boolean leftHand,
                                       PoseStack poseStack, MultiBufferSource buffers, int light, int overlay,
                                       BakedModel model, CallbackInfo ci,
                                       @Share("transformation") LocalRef<ItemTransform> captured) {
        ItemFrame frame = ItemRendererStates.ITEM_FRAME;
        ItemRendererStates.DIRECTIONS = frame == null
                ? null
                : cullforge$facesFor(frame, stack, captured.get());
    }

    @Unique
    private @Nullable Direction[] cullforge$facesFor(ItemFrame frame, ItemStack stack,
                                                     ItemTransform transform) {
        boolean blockItem = stack.getItem() instanceof BlockItem;
        boolean canCull = ((!blockItem && !frame.isInvisible()) || CullingUtils.shouldCullBack(frame))
                && TransformationUtils.canCullTransformation(transform);
        Vec3 cameraPos = ItemRendererStates.CAMERA.getPosition();
        Vec3 framePos = frame.position();
        double distance = cameraPos.distanceTo(framePos);

        if (blockItem && distance <= 3) {
            return null;
        }
        if (CullForge.CONFIG.useItemFrameLOD && !blockItem
                && distance > CullForge.CONFIG.itemFrameLODRange) {
            return canCull
                    ? new Direction[]{Direction.SOUTH}
                    : new Direction[]{Direction.SOUTH, Direction.NORTH};
        }
        if (cullforge$threeFaceApplies(frame, transform, distance)) {
            int rotation = frame.getRotation() * 45;
            Direction facing = frame.getDirection();
            return new Direction[]{
                    DirectionUtils.shiftDirection(facing,
                            cameraPos.x > framePos.x ? Direction.EAST : Direction.WEST, rotation),
                    DirectionUtils.shiftDirection(facing,
                            cameraPos.y > framePos.y ? Direction.UP : Direction.DOWN, rotation),
                    DirectionUtils.shiftDirection(facing,
                            cameraPos.z > framePos.z ? Direction.SOUTH : Direction.NORTH, rotation)};
        }
        if (!canCull) {
            return null;
        }
        return DirectionUtils.getAllDirectionsExcluding(
                DirectionUtils.changeDirectionUsingTransformation(Direction.NORTH, transform));
    }

    @Unique
    private boolean cullforge$threeFaceApplies(ItemFrame frame, ItemTransform transform, double distance) {
        return CullForge.CONFIG.useItemFrame3FaceCulling
                && distance > CullForge.CONFIG.itemFrame3FaceCullingRange
                && frame.getRotation() % 2 == 0
                && transform.rotation.y() == 0
                && transform.rotation.x() == 0
                && transform.rotation.z() == 0;
    }
}
