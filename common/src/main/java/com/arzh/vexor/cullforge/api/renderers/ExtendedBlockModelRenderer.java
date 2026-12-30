package com.arzh.vexor.cullforge.api.renderers;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public interface ExtendedBlockModelRenderer {
    void cullforge$renderQuad(PoseStack.Pose pose, VertexConsumer vertices, float red, float green, float blue,
                              float alpha, BakedQuad bakedQuad, int light, int overlay);

    void cullforge$renderModelWithoutFace(PoseStack.Pose pose, VertexConsumer vertices,
                                          @Nullable BlockState state, BakedModel bakedModel, float red,
                                          float green, float blue, float alpha, int light, int overlay,
                                          Direction withoutFace);

    void cullforge$renderQuadsWithoutFace(PoseStack.Pose pose, VertexConsumer vertices, float red, float green,
                                          float blue, float alpha, List<BakedQuad> quads, int light, int overlay,
                                          Direction withoutFace);

    void cullforge$renderModelForFace(PoseStack.Pose pose, VertexConsumer vertices, @Nullable BlockState state,
                                      BakedModel bakedModel, float red, float green, float blue, float alpha,
                                      int light, int overlay, Direction forFace);

    void cullforge$renderQuadsForFace(PoseStack.Pose pose, VertexConsumer vertices, float red, float green,
                                      float blue, float alpha, List<BakedQuad> quads, int light, int overlay,
                                      Direction forFace);

    void cullforge$renderModelFor3Faces(PoseStack.Pose pose, VertexConsumer vertices, @Nullable BlockState state,
                                        BakedModel bakedModel, float red, float green, float blue, float alpha,
                                        int light, int overlay, Direction faceX, Direction faceY, Direction faceZ);

    void cullforge$renderQuadsFor3Faces(PoseStack.Pose pose, VertexConsumer vertices, float red, float green,
                                        float blue, float alpha, List<BakedQuad> quads, int light, int overlay,
                                        Direction faceX, Direction faceY, Direction faceZ);

    void cullforge$renderModelForFaces(PoseStack.Pose pose, VertexConsumer vertices, @Nullable BlockState state,
                                       BakedModel bakedModel, float red, float green, float blue, float alpha,
                                       int light, int overlay, Direction[] faces);

    void cullforge$renderQuadsForFaces(PoseStack.Pose post, VertexConsumer vertices, float red, float green,
                                       float blue, float alpha, List<BakedQuad> quads, int light, int overlay,
                                       Direction[] faces);
}
