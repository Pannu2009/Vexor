package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IModelHoldingBlockState;
import com.arzh.vexor.dynamicfix.dynamicresources.ModelLocationCache;
import com.arzh.vexor.dynamicfix.util.DynamicOverridableMap;
import java.util.Map;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block models are resolved on demand and memoised on the block state itself,
 * so startup does not bake a model for every state. The vanilla cache map is
 * swapped for a computing map for anything that still reads it directly.
 */
@Mixin(BlockModelShaper.class)
@ClientOnlyMixin
public class BlockModelShaperMixin {
    @Shadow
    @Final
    private ModelManager modelManager;

    @Shadow
    private Map<BlockState, BakedModel> modelByStateCache;

    @Inject(method = {"<init>", "replaceCache"}, at = @At("RETURN"))
    private void dynamicfix$installLazyCache(CallbackInfo ci) {
        this.modelByStateCache = new DynamicOverridableMap<>(BlockState.class,
                state -> this.modelManager.getModel(ModelLocationCache.get(state)));
        // Models memoised on states belong to the previous cache generation.
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                if (state instanceof IModelHoldingBlockState holder) {
                    holder.dynamicfix$setModel(null);
                }
            }
        }
    }

    @Unique
    private BakedModel dynamicfix$resolveModel(BlockState state) {
        ModelResourceLocation location = ModelLocationCache.get(state);
        BakedModel model = location == null ? null : this.modelManager.getModel(location);
        return model != null ? model : this.modelManager.getMissingModel();
    }

    /**
     * @author Vexor DynamicFix
     * @reason Serve the model memoised on the state, resolving it lazily on first use.
     */
    @Overwrite
    public BakedModel getBlockModel(BlockState state) {
        if (!(state instanceof IModelHoldingBlockState holder)) {
            return dynamicfix$resolveModel(state);
        }
        BakedModel model = holder.dynamicfix$getModel();
        if (model == null) {
            model = dynamicfix$resolveModel(state);
            holder.dynamicfix$setModel(model);
        }
        return model;
    }
}
