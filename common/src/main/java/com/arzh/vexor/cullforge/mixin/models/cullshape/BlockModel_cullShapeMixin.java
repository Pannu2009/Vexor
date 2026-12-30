package com.arzh.vexor.cullforge.mixin.models.cullshape;

import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.api.model.CullShapeElement;
import com.arzh.vexor.cullforge.api.model.ExtendedUnbakedModel;
import com.arzh.vexor.cullforge.utils.ShapeUtils;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.math.OctahedralGroup;
import com.mojang.math.Transformation;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Mixin(BlockModel.class)
public abstract class BlockModel_cullShapeMixin implements ExtendedUnbakedModel {

    @Shadow
    @Nullable
    protected BlockModel parent;

    @Shadow
    public abstract List<BlockElement> getElements();

    @Unique
    private @Nullable List<CullShapeElement> cullforge$declaredCullShapes;

    @Unique
    private boolean cullforge$deriveShapeFromModel;

    @Override
    public void cullforge$setCullShapeElements(@Nullable List<CullShapeElement> cullShapeElements) {
        this.cullforge$declaredCullShapes = cullShapeElements;
    }

    @Override
    public @Nullable List<CullShapeElement> cullforge$getCullShapeElements(ResourceLocation id) {
        if (this.cullforge$declaredCullShapes != null) {
            return this.cullforge$declaredCullShapes;
        }
        return this.parent == null
                ? null
                : ((ExtendedUnbakedModel) this.parent).cullforge$getCullShapeElements(id);
    }

    @Override
    public void cullforge$setUseModelShape(boolean useModelShape) {
        this.cullforge$deriveShapeFromModel = useModelShape;
    }

    @Override
    public boolean cullforge$getUseModelShape(ResourceLocation id) {
        return this.cullforge$deriveShapeFromModel;
    }

    @Override
    public BlockElementFace cullforge$modifyElementFace(BlockElementFace elementFace) {
        return elementFace;
    }

    @Redirect(
            method = "<clinit>",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/google/gson/GsonBuilder;create()Lcom/google/gson/Gson;"
            )
    )
    private static Gson cullforge$withCullShapeAdapter(GsonBuilder builder) {
        return builder.registerTypeAdapter(CullShapeElement.class, new CullShapeElement.Deserializer()).create();
    }

    @Redirect(
            method = {"bake(Lnet/minecraft/client/resources/model/ModelBaker;"
                    + "Lnet/minecraft/client/renderer/block/model/BlockModel;Ljava/util/function/Function;"
                    + "Lnet/minecraft/client/resources/model/ModelState;Z)"
                    + "Lnet/minecraft/client/resources/model/BakedModel;", "bakeVanilla"},
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"
            )
    )
    private Object cullforge$faceThroughHook(Map<Direction, BlockElementFace> faces, Object direction) {
        return this.cullforge$modifyElementFace(faces.get((Direction) direction));
    }

    @Inject(
            method = "bake(Lnet/minecraft/client/resources/model/ModelBaker;"
                    + "Lnet/minecraft/client/renderer/block/model/BlockModel;Ljava/util/function/Function;"
                    + "Lnet/minecraft/client/resources/model/ModelState;Z)"
                    + "Lnet/minecraft/client/resources/model/BakedModel;",
            at = @At("RETURN")
    )
    private void cullforge$attachCullShape(ModelBaker baker, BlockModel parent,
                                           Function<Material, TextureAtlasSprite> textureGetter,
                                           ModelState settings, boolean hasDepth,
                                           CallbackInfoReturnable<BakedModel> cir) {
        BakedModel baked = cir.getReturnValue();
        if (baked == null) {
            return;
        }
        BakedOpacity bakedApi = (BakedOpacity) baked;
        if (!bakedApi.cullforge$canSetCullingShape()) {
            return;
        }

        ResourceLocation id = parent.parentLocation;
        VoxelShape shape = null;
        if (this.cullforge$getUseModelShape(id)) {
            shape = this.cullforge$shapeFromElements(settings);
        } else {
            List<CullShapeElement> declared = this.cullforge$getCullShapeElements(id);
            if (declared != null && !declared.isEmpty()) {
                shape = Shapes.empty();
                for (CullShapeElement element : declared) {
                    shape = ShapeUtils.orUnoptimized(shape, Block.box(
                            element.from.x, element.from.y, element.from.z,
                            element.to.x, element.to.y, element.to.z));
                }
            }
        }
        bakedApi.cullforge$setCullingShape(shape);
    }

    @Unique
    private @Nullable VoxelShape cullforge$shapeFromElements(ModelState settings) {
        List<BlockElement> elements = this.getElements();
        if (elements == null || elements.isEmpty()) {
            return null;
        }
        VoxelShape shape = Shapes.empty();
        for (BlockElement element : elements) {
            boolean axisAligned = element.rotation == null || element.rotation.angle() == 0;
            boolean wellFormed = element.from.x <= element.to.x
                    && element.from.y <= element.to.y
                    && element.from.z <= element.to.z;
            if (axisAligned && wellFormed) {
                shape = ShapeUtils.orUnoptimized(shape, Block.box(
                        element.from.x, element.from.y, element.from.z,
                        element.to.x, element.to.y, element.to.z));
            }
        }
        if (settings.getRotation() != Transformation.identity()) {
            OctahedralGroup group = ShapeUtils.MATRIX_TO_OCTAHEDRAL.get(settings.getRotation().getMatrix());
            if (group != null) {
                shape = ShapeUtils.rotate(shape, group);
            }
        }
        return shape;
    }
}
