package com.arzh.vexor.cullforge.mixin.models;

import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.api.data.QuadBounds;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.api.sprite.SpriteOpacity;
import com.arzh.vexor.cullforge.utils.DirectionBits;
import com.arzh.vexor.cullforge.utils.VertexUtils;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;
import java.util.Map;

@Mixin(SimpleBakedModel.class)
public abstract class SimpleBakedModel_cacheMixin implements BakedOpacity {

    @Shadow
    @Final
    protected Map<Direction, List<BakedQuad>> culledFaces;

    @Shadow
    @Final
    protected List<BakedQuad> unculledFaces;

    @Unique
    private @Nullable VoxelShape cullforge$storedCullShape;

    @Unique
    private boolean cullforge$shapeOptimised;

    @Override
    public void cullforge$resetTranslucencyCache(BlockState state) {
        DirectionBits quadlessFaces = new DirectionBits();
        boolean translucent = false;

        for (Map.Entry<Direction, List<BakedQuad>> entry : this.culledFaces.entrySet()) {
            if (entry.getValue().isEmpty()) {
                quadlessFaces.add(entry.getKey());
            } else if (!translucent) {
                translucent = cullforge$anyQuadTranslucent(entry.getValue());
            }
        }
        if (!translucent) {
            translucent = cullforge$anyQuadTranslucent(this.unculledFaces);
        }

        StateCulling stateApi = (StateCulling) state;
        stateApi.cullforge$setHasQuadsOnSide(quadlessFaces.getBits());
        stateApi.cullforge$setHasTextureTranslucency(translucent);
    }

    @Unique
    private static boolean cullforge$anyQuadTranslucent(List<BakedQuad> quads) {
        boolean found = false;
        for (BakedQuad quad : quads) {
            SpriteOpacity spriteApi = (SpriteOpacity) quad.getSprite();
            NativeImage image = spriteApi.cullforge$getUnmipmappedImage();
            QuadBounds bounds = VertexUtils.getQuadUvBounds(quad, image.getWidth(), image.getHeight());
            if (spriteApi.cullforge$hasTranslucency(bounds)) {
                found = true;
            }
        }
        return found;
    }

    @Override
    public @Nullable VoxelShape cullforge$getCullingShape(BlockState state) {
        if (!this.cullforge$shapeOptimised) {
            if (this.cullforge$storedCullShape != null) {
                this.cullforge$storedCullShape = this.cullforge$storedCullShape.optimize();
            }
            this.cullforge$shapeOptimised = true;
        }
        return this.cullforge$storedCullShape;
    }

    @Override
    public void cullforge$setCullingShape(VoxelShape cullingShape) {
        this.cullforge$storedCullShape = cullingShape;
    }

    @Override
    public boolean cullforge$canSetCullingShape() {
        return true;
    }
}
