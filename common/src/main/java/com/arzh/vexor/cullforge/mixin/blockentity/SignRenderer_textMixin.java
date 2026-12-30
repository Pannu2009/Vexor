package com.arzh.vexor.cullforge.mixin.blockentity;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import com.arzh.vexor.cullforge.utils.MathUtils;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.SignRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SignRenderer.class)
public class SignRenderer_textMixin {

    @WrapWithCondition(
            method = "renderSignWithText(Lnet/minecraft/world/level/block/entity/SignBlockEntity;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "IILnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/SignBlock;"
                    + "Lnet/minecraft/world/level/block/state/properties/WoodType;Lnet/minecraft/client/model/Model;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/SignRenderer;renderSignText("
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SignText;"
                            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;IIIZ)V",
                    ordinal = 0
            )
    )
    private boolean cullforge$frontTextVisible(SignRenderer renderer, BlockPos pos, SignText text,
                                               PoseStack poseStack, MultiBufferSource buffers,
                                               int light, int overlay, int color, boolean front,
                                               @Local(argsOnly = true) BlockState state,
                                               @Local(argsOnly = true) Model model) {
        return cullforge$textVisible(pos, state, model, true);
    }

    @WrapWithCondition(
            method = "renderSignWithText(Lnet/minecraft/world/level/block/entity/SignBlockEntity;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "IILnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/block/SignBlock;"
                    + "Lnet/minecraft/world/level/block/state/properties/WoodType;Lnet/minecraft/client/model/Model;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/SignRenderer;renderSignText("
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SignText;"
                            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;IIIZ)V",
                    ordinal = 1
            )
    )
    private boolean cullforge$backTextVisible(SignRenderer renderer, BlockPos pos, SignText text,
                                              PoseStack poseStack, MultiBufferSource buffers,
                                              int light, int overlay, int color, boolean front,
                                              @Local(argsOnly = true) BlockState state,
                                              @Local(argsOnly = true) Model model) {
        return cullforge$textVisible(pos, state, model, false);
    }

    @Unique
    private boolean cullforge$textVisible(BlockPos pos, BlockState state, Model model, boolean front) {
        if (!CullForge.CONFIG.signTextCulling) {
            return true;
        }
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 centre = pos.getCenter();
        if (state.hasProperty(WallSignBlock.FACING) && cameraPos != null) {
            Direction facing = state.getValue(WallSignBlock.FACING);
            Vec3 reference = model instanceof SignRenderer.SignModel
                    ? centre.subtract(facing.getStepX() * 0.39, 0, facing.getStepZ() * 0.39)
                    : centre;
            boolean hidden = CullingUtils.shouldHideWallSignText(facing, reference, cameraPos);
            return front != hidden;
        }
        double angle = state.getValue(StandingSignBlock.ROTATION) * MathUtils.ONE_SIGN_ROTATION;
        return front
                ? !MathUtils.isBehindLine(angle, centre, cameraPos)
                : !MathUtils.isBehindLine(angle, cameraPos, centre);
    }
}
