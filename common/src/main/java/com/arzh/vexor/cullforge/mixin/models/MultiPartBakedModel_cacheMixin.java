package com.arzh.vexor.cullforge.mixin.models;

import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.api.quad.QuadOpacity;
import com.arzh.vexor.cullforge.platform.Services;
import com.arzh.vexor.cullforge.utils.BitUtils;
import com.arzh.vexor.cullforge.utils.CullingUtils;
import com.arzh.vexor.cullforge.utils.DirectionUtils;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;
import java.util.function.Predicate;

@Mixin(value = MultiPartBakedModel.class, priority = 1010)
public abstract class MultiPartBakedModel_cacheMixin implements BakedOpacity {

    @Shadow
    @Final
    private List<Pair<Predicate<BlockState>, BakedModel>> selectors;

    @Override
    public void cullforge$resetTranslucencyCache(BlockState state) {

        byte quadlessFaces = 0;
        boolean translucent = false;
        for (Direction face : DirectionUtils.DIRECTIONS) {
            List<BakedQuad> faceQuads = Services.PLATFORM.getQuads(
                    (BakedModel) this, state, face, CullingUtils.RANDOM,
                    EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (faceQuads.isEmpty()) {
                quadlessFaces = BitUtils.set(quadlessFaces, face.ordinal());
            } else if (!translucent) {
                for (BakedQuad quad : faceQuads) {
                    if (((QuadOpacity) (Object) quad).cullforge$getTextureTranslucency()) {
                        translucent = true;
                        break;
                    }
                }
            }
        }
        StateCulling stateApi = (StateCulling) state;
        stateApi.cullforge$setHasQuadsOnSide(quadlessFaces);
        stateApi.cullforge$setHasTextureTranslucency(translucent);

    }

    @Override
    public @Nullable VoxelShape cullforge$getCullingShape(BlockState state) {
        VoxelShape combined = null;
        for (Pair<Predicate<BlockState>, BakedModel> selector : this.selectors) {
            if (!selector.getLeft().test(state)) {
                continue;
            }
            VoxelShape part = ((BakedOpacity) selector.getRight()).cullforge$getCullingShape(state);
            if (part == null) {
                continue;
            }
            combined = combined == null ? part : Shapes.or(combined, part);
        }
        return combined;
    }
}
