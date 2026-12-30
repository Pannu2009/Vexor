package com.arzh.vexor.cullforge.mixin.renderers;

import com.arzh.vexor.cullforge.api.renderers.ExtendedBlockModelRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRenderer_cullMixin implements ExtendedBlockModelRenderer {

    @Shadow
    @Final
    private static Direction[] DIRECTIONS;

    @Unique
    private final RandomSource cullforge$random = new SingleThreadedRandomSource(42L);

    @Override
    public void cullforge$renderQuad(PoseStack.Pose pose, VertexConsumer vertices, float red, float green,
                                     float blue, float alpha, BakedQuad quad, int light, int overlay) {
        if (quad.isTinted()) {
            vertices.putBulkData(pose, quad,
                    Mth.clamp(red, 0.0f, 1.0f), Mth.clamp(green, 0.0f, 1.0f),
                    Mth.clamp(blue, 0.0f, 1.0f), Mth.clamp(alpha, 0.0f, 1.0f),
                    light, overlay);
        } else {
            vertices.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, light, overlay);
        }
    }

    @Unique
    private List<BakedQuad> cullforge$quadsFor(BakedModel model, @Nullable BlockState state,
                                               @Nullable Direction side) {
        cullforge$random.setSeed(42L);
        return model.getQuads(state, side, cullforge$random);
    }

    @Unique
    private void cullforge$emit(PoseStack.Pose pose, VertexConsumer vertices, float red, float green,
                                float blue, float alpha, List<BakedQuad> quads, int light, int overlay,
                                Predicate<Direction> keep) {
        for (BakedQuad quad : quads) {
            if (keep.test(quad.getDirection())) {
                cullforge$renderQuad(pose, vertices, red, green, blue, alpha, quad, light, overlay);
            }
        }
    }

    @Unique
    private void cullforge$emitModel(PoseStack.Pose pose, VertexConsumer vertices, @Nullable BlockState state,
                                     BakedModel model, float red, float green, float blue, float alpha,
                                     int light, int overlay, Direction[] listedFaces,
                                     Predicate<Direction> unculledFilter) {
        for (Direction face : listedFaces) {
            cullforge$emit(pose, vertices, red, green, blue, alpha,
                    cullforge$quadsFor(model, state, face), light, overlay, dir -> true);
        }
        cullforge$emit(pose, vertices, red, green, blue, alpha,
                cullforge$quadsFor(model, state, null), light, overlay, unculledFilter);
    }

    @Unique
    private static Predicate<Direction> cullforge$memberOf(Direction[] faces) {
        return dir -> {
            for (Direction face : faces) {
                if (face == dir) {
                    return true;
                }
            }
            return false;
        };
    }

    @Override
    public void cullforge$renderModelWithoutFace(PoseStack.Pose pose, VertexConsumer vertices,
                                                 @Nullable BlockState state, BakedModel model, float red,
                                                 float green, float blue, float alpha, int light, int overlay,
                                                 Direction withoutFace) {
        List<Direction> listed = new ArrayList<>(DIRECTIONS.length);
        for (Direction face : DIRECTIONS) {
            if (face != withoutFace) {
                listed.add(face);
            }
        }
        cullforge$emitModel(pose, vertices, state, model, red, green, blue, alpha, light, overlay,
                listed.toArray(new Direction[0]), dir -> dir != withoutFace);
    }

    @Override
    public void cullforge$renderQuadsWithoutFace(PoseStack.Pose pose, VertexConsumer vertices, float red,
                                                 float green, float blue, float alpha, List<BakedQuad> quads,
                                                 int light, int overlay, Direction withoutFace) {
        cullforge$emit(pose, vertices, red, green, blue, alpha, quads, light, overlay,
                dir -> dir != withoutFace);
    }

    @Override
    public void cullforge$renderModelForFace(PoseStack.Pose pose, VertexConsumer vertices,
                                             @Nullable BlockState state, BakedModel model, float red, float green,
                                             float blue, float alpha, int light, int overlay, Direction forFace) {
        cullforge$emitModel(pose, vertices, state, model, red, green, blue, alpha, light, overlay,
                new Direction[]{forFace}, dir -> dir == forFace);
    }

    @Override
    public void cullforge$renderQuadsForFace(PoseStack.Pose pose, VertexConsumer vertices, float red,
                                             float green, float blue, float alpha, List<BakedQuad> quads,
                                             int light, int overlay, Direction forFace) {
        cullforge$emit(pose, vertices, red, green, blue, alpha, quads, light, overlay,
                dir -> dir == forFace);
    }

    @Override
    public void cullforge$renderModelFor3Faces(PoseStack.Pose pose, VertexConsumer vertices,
                                               @Nullable BlockState state, BakedModel model, float red, float green,
                                               float blue, float alpha, int light, int overlay,
                                               Direction faceX, Direction faceY, Direction faceZ) {
        Direction[] faces = {faceX, faceY, faceZ};
        cullforge$emitModel(pose, vertices, state, model, red, green, blue, alpha, light, overlay,
                faces, cullforge$memberOf(faces));
    }

    @Override
    public void cullforge$renderQuadsFor3Faces(PoseStack.Pose pose, VertexConsumer vertices, float red,
                                               float green, float blue, float alpha, List<BakedQuad> quads,
                                               int light, int overlay,
                                               Direction faceX, Direction faceY, Direction faceZ) {
        cullforge$emit(pose, vertices, red, green, blue, alpha, quads, light, overlay,
                cullforge$memberOf(new Direction[]{faceX, faceY, faceZ}));
    }

    @Override
    public void cullforge$renderModelForFaces(PoseStack.Pose pose, VertexConsumer vertices,
                                              @Nullable BlockState state, BakedModel model, float red, float green,
                                              float blue, float alpha, int light, int overlay, Direction[] faces) {
        cullforge$emitModel(pose, vertices, state, model, red, green, blue, alpha, light, overlay,
                faces, cullforge$memberOf(faces));
    }

    @Override
    public void cullforge$renderQuadsForFaces(PoseStack.Pose pose, VertexConsumer vertices, float red,
                                              float green, float blue, float alpha, List<BakedQuad> quads,
                                              int light, int overlay, Direction[] faces) {
        cullforge$emit(pose, vertices, red, green, blue, alpha, quads, light, overlay,
                cullforge$memberOf(faces));
    }
}
