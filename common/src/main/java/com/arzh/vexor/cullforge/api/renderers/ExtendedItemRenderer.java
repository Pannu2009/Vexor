package com.arzh.vexor.cullforge.api.renderers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface ExtendedItemRenderer {
    void cullforge$renderBakedItemModelWithoutFace(BakedModel model, ItemStack stack, int light, int overlay,
                                                   PoseStack poseStack, VertexConsumer vertices,
                                                   @Nullable Direction withoutFace);

    void cullforge$renderBakedItemModelForFace(BakedModel model, ItemStack stack, int light, int overlay,
                                               PoseStack poseStack, VertexConsumer vertices, Direction face);

    void cullforge$renderBakedItemModelOnly3Faces(BakedModel model, ItemStack stack, int light, int overlay,
                                                  PoseStack poseStack, VertexConsumer vertices,
                                                  Direction faceX, Direction faceY, Direction faceZ);

    void cullforge$renderItemFrameItem(ItemStack stack, PoseStack poseStack, MultiBufferSource multiBufferSource,
                                       int light, ItemFrame frame, Camera camera);
}
