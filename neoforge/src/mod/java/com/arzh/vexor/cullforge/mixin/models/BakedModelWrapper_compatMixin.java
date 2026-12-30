package com.arzh.vexor.cullforge.mixin.models;

import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BakedModelWrapper.class)
public class BakedModelWrapper_compatMixin implements BakedOpacity {

    @Final
    @Shadow
    protected BakedModel originalModel;

    @Unique
    private BakedOpacity cullforge$delegate() {
        return (BakedOpacity) originalModel;
    }

    @Override
    public void cullforge$resetTranslucencyCache(BlockState state) {
        cullforge$delegate().cullforge$resetTranslucencyCache(state);
    }

    @Override
    public @Nullable VoxelShape cullforge$getCullingShape(BlockState state) {
        return cullforge$delegate().cullforge$getCullingShape(state);
    }

    @Override
    public void cullforge$setCullingShape(VoxelShape cullingShape) {
        cullforge$delegate().cullforge$setCullingShape(cullingShape);
    }

    @Override
    public boolean cullforge$canSetCullingShape() {
        return cullforge$delegate().cullforge$canSetCullingShape();
    }
}
