package com.arzh.vexor.cullforge.mixin.entities;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.map.MapOpacity;
import com.arzh.vexor.cullforge.api.renderers.ExtendedBlockModelRenderer;
import com.arzh.vexor.cullforge.api.renderers.ExtendedItemRenderer;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemFrameRenderer.class, priority = 1200)
public abstract class ItemFrameRenderer_cullMixin<T extends ItemFrame> extends EntityRenderer<T> {

    @Unique
    private static final Direction[] cullforge$EDGE_FACES = {
            Direction.DOWN, Direction.UP, Direction.WEST, Direction.EAST
    };

    @Shadow
    @Final
    private BlockRenderDispatcher blockRenderer;

    @Shadow
    @Final
    private ItemRenderer itemRenderer;

    @Shadow
    protected abstract ModelResourceLocation getFrameModelResourceLoc(T entity, ItemStack stack);

    @Shadow
    protected abstract int getLightVal(T itemFrame, int glowLight, int regularLight);

    @Shadow
    public abstract Vec3 getRenderOffset(T itemFrame, float partialTick);

    protected ItemFrameRenderer_cullMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/decoration/ItemFrame;"
                    + "FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render("
                            + "Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void cullforge$renderFrame(T frame, float entityYaw, float partialTick, PoseStack poseStack,
                                       MultiBufferSource buffers, int packedLight, CallbackInfo ci) {
        if (!CullForge.CONFIG.useCustomItemFrameRenderer) {
            return;
        }
        ci.cancel();
        poseStack.pushPose();
        Direction facing = frame.getDirection();
        Vec3 offset = getRenderOffset(frame, partialTick);
        poseStack.translate(-offset.x(), -offset.y(), -offset.z());
        poseStack.translate(facing.getStepX() * 0.46875, facing.getStepY() * 0.46875,
                facing.getStepZ() * 0.46875);
        poseStack.mulPose(Axis.XP.rotationDegrees(frame.getXRot()));
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - frame.getYRot()));

        boolean invisible = frame.isInvisible();
        ItemStack stack = frame.getItem();
        boolean frontHiddenByMap = false;
        if (!stack.isEmpty()) {
            poseStack.pushPose();
            MapId mapId = frame.getFramedMapId(stack);
            if (mapId != null) {
                frontHiddenByMap = cullforge$renderMap(frame, facing, invisible, mapId,
                        poseStack, buffers, packedLight);
            } else {
                cullforge$renderHeldItem(frame, stack, invisible, poseStack, buffers, packedLight);
            }
            poseStack.popPose();
        }
        if (!invisible) {
            cullforge$renderFrameModel(frame, stack, frontHiddenByMap, poseStack, buffers, packedLight);
        }
        poseStack.popPose();
    }

    /** Returns whether the opaque map lets the frame's front face be skipped. */
    @Unique
    private boolean cullforge$renderMap(T frame, Direction facing, boolean invisible, MapId mapId,
                                        PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        MapItemSavedData mapData = MapItem.getSavedData(mapId, frame.level());
        if (mapData == null || !CullingUtils.shouldShowMapFace(facing, frame.position(),
                entityRenderDispatcher.camera.getPosition())) {
            return false;
        }
        boolean skipFront = !((MapOpacity) mapData).cullforge$hasTransparency();
        double zOffset;
        if (invisible) {
            zOffset = 0.5;
        } else if (skipFront) {
            double scaledDistSq = entityRenderDispatcher.distanceToSqr(frame) / 5000;
            zOffset = scaledDistSq > 6 ? Math.max(0.4452 - scaledDistSq, 0.4) : 0.4452;
        } else {
            zOffset = 0.4375;
        }
        poseStack.translate(0.0, 0.0, zOffset);
        poseStack.mulPose(Axis.ZP.rotationDegrees((frame.getRotation() % 4 * 2) * 360.0f / 8.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0f));
        poseStack.scale(0.0078125f, 0.0078125f, 0.0078125f);
        poseStack.translate(-64.0, -64.0, 0.0);
        poseStack.translate(0.0, 0.0, -1.0);
        Minecraft.getInstance().gameRenderer.getMapRenderer().render(poseStack, buffers, mapId, mapData,
                true, getLightVal(frame, LightTexture.FULL_SKY | 0xD2, packedLight));
        return skipFront;
    }

    @Unique
    private void cullforge$renderHeldItem(T frame, ItemStack stack, boolean invisible,
                                          PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        poseStack.translate(0.0, 0.0, invisible ? 0.5 : 0.4375);
        poseStack.mulPose(Axis.ZP.rotationDegrees(frame.getRotation() * 360.0f / 8.0f));
        int light = getLightVal(frame, LightTexture.FULL_BRIGHT, packedLight);
        poseStack.scale(0.5f, 0.5f, 0.5f);
        ((ExtendedItemRenderer) itemRenderer).cullforge$renderItemFrameItem(stack, poseStack, buffers,
                light, frame, entityRenderDispatcher.camera);
    }

    @Unique
    private void cullforge$renderFrameModel(T frame, ItemStack stack, boolean skipFront,
                                            PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        BakedModel model = blockRenderer.getBlockModelShaper().getModelManager()
                .getModel(getFrameModelResourceLoc(frame, stack));
        poseStack.translate(-0.5, -0.5, -0.5);
        ExtendedBlockModelRenderer extended =
                (ExtendedBlockModelRenderer) blockRenderer.getModelRenderer();
        boolean cullBack = CullingUtils.shouldCullBack(frame);
        VertexConsumer vertices = buffers.getBuffer(Sheets.solidBlockSheet());
        if (cullBack && skipFront) {
            extended.cullforge$renderModelForFaces(poseStack.last(), vertices, null, model,
                    1.0f, 1.0f, 1.0f, 1.0f, packedLight, OverlayTexture.NO_OVERLAY,
                    cullforge$EDGE_FACES);
        } else if (cullBack) {
            extended.cullforge$renderModelWithoutFace(poseStack.last(), vertices, null, model,
                    1.0f, 1.0f, 1.0f, 1.0f, packedLight, OverlayTexture.NO_OVERLAY, Direction.SOUTH);
        } else if (skipFront) {
            extended.cullforge$renderModelWithoutFace(poseStack.last(), vertices, null, model,
                    1.0f, 1.0f, 1.0f, 1.0f, packedLight, OverlayTexture.NO_OVERLAY, Direction.NORTH);
        } else {
            blockRenderer.getModelRenderer().renderModel(poseStack.last(), vertices, null, model,
                    1.0f, 1.0f, 1.0f, packedLight, OverlayTexture.NO_OVERLAY);
        }
    }
}
