package com.arzh.vexor.cullforge.mixin.models;

import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.api.sprite.SpriteOpacity;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BuiltInModel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BuiltInModel.class)
public abstract class BuiltInModel_cacheMixin implements BakedOpacity {

    @Shadow
    @Final
    private TextureAtlasSprite particleTexture;

    @Unique
    private @Nullable VoxelShape cullforge$storedCullShape;

    @Override
    public void cullforge$resetTranslucencyCache(BlockState state) {
        // Built-in models have no quads to probe; the particle sprite is
        // the only opacity signal, and empty-face bits stay untouched.
        boolean translucent = ((SpriteOpacity) this.particleTexture).cullforge$hasTranslucency();
        ((StateCulling) state).cullforge$setHasTextureTranslucency(translucent);
    }

    @Override
    public @Nullable VoxelShape cullforge$getCullingShape(BlockState state) {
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
