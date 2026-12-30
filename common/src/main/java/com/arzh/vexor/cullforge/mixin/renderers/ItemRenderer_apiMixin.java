package com.arzh.vexor.cullforge.mixin.renderers;

import com.arzh.vexor.cullforge.api.renderers.ExtendedItemRenderer;
import com.arzh.vexor.cullforge.states.ItemRendererStates;
import com.arzh.vexor.cullforge.utils.DirectionUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemRenderer.class)
public abstract class ItemRenderer_apiMixin implements ExtendedItemRenderer {

    @Shadow
    protected abstract void renderModelLists(BakedModel model, ItemStack stack, int light, int overlay,
                                             PoseStack poseStack, VertexConsumer vertices);

    @Shadow
    public abstract void renderStatic(ItemStack stack, ItemDisplayContext context, int light, int overlay,
                                      PoseStack poseStack, MultiBufferSource buffers,
                                      @Nullable Level level, int seed);

    @Unique
    private void cullforge$emitWithDirections(Direction[] allowed, BakedModel model, ItemStack stack,
                                              int light, int overlay, PoseStack pose, VertexConsumer vertices) {
        ItemRendererStates.DIRECTIONS = allowed;
        renderModelLists(model, stack, light, overlay, pose, vertices);
        ItemRendererStates.DIRECTIONS = null;
    }

    @Override
    public void cullforge$renderBakedItemModelWithoutFace(BakedModel model, ItemStack stack, int light,
                                                          int overlay, PoseStack pose, VertexConsumer vertices,
                                                          @Nullable Direction withoutFace) {
        cullforge$emitWithDirections(DirectionUtils.getAllDirectionsExcluding(withoutFace),
                model, stack, light, overlay, pose, vertices);
    }

    @Override
    public void cullforge$renderBakedItemModelOnly3Faces(BakedModel model, ItemStack stack, int light,
                                                         int overlay, PoseStack pose, VertexConsumer vertices,
                                                         Direction faceX, Direction faceY, Direction faceZ) {
        cullforge$emitWithDirections(new Direction[]{faceX, faceY, faceZ},
                model, stack, light, overlay, pose, vertices);
    }

    @Override
    public void cullforge$renderBakedItemModelForFace(BakedModel model, ItemStack stack, int light,
                                                      int overlay, PoseStack pose, VertexConsumer vertices,
                                                      Direction face) {
        cullforge$emitWithDirections(new Direction[]{face}, model, stack, light, overlay, pose, vertices);
    }

    @Override
    public void cullforge$renderItemFrameItem(ItemStack stack, PoseStack pose, MultiBufferSource buffers,
                                              int light, ItemFrame frame, Camera camera) {
        ItemRendererStates.ITEM_FRAME = frame;
        ItemRendererStates.CAMERA = camera;
        renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, frame.level(), frame.getId());
        ItemRendererStates.ITEM_FRAME = null;
        ItemRendererStates.CAMERA = null;
    }
}
