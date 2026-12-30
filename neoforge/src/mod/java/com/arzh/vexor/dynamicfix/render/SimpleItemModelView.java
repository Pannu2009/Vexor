package com.arzh.vexor.dynamicfix.render;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reusable view over a baked item model that only exposes the faces the
 * fast item renderer draws; everything else delegates to the wrapped model.
 */
public class SimpleItemModelView implements BakedModel {
    private BakedModel wrapped;
    private FastItemRenderType renderType;
    private final List<BakedQuad> filteredQuads = new ObjectArrayList<>();

    public void setItem(BakedModel model) {
        this.wrapped = model;
    }

    public void setType(FastItemRenderType type) {
        this.renderType = type;
    }

    private boolean faceIsDrawn(@Nullable Direction direction) {
        if (this.renderType == FastItemRenderType.SIMPLE_ITEM) {
            return direction == Direction.SOUTH;
        }
        return direction == Direction.UP
                || direction == Direction.EAST
                || direction == Direction.NORTH;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        List<BakedQuad> all = this.wrapped.getQuads(state, side, rand);
        if (this.faceIsDrawn(side)) {
            return all;
        }
        this.filteredQuads.clear();
        for (int i = 0; i < all.size(); i++) {
            BakedQuad quad = all.get(i);
            if (this.faceIsDrawn(quad.getDirection())) {
                this.filteredQuads.add(quad);
            }
        }
        return this.filteredQuads;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return this.wrapped.useAmbientOcclusion();
    }

    @Override
    public boolean isGui3d() {
        return this.wrapped.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return this.wrapped.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return this.wrapped.isCustomRenderer();
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return this.wrapped.getParticleIcon();
    }

    @Override
    public ItemTransforms getTransforms() {
        return this.wrapped.getTransforms();
    }

    @Override
    public ItemOverrides getOverrides() {
        return this.wrapped.getOverrides();
    }
}
