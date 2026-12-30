package com.arzh.vexor.cullforge.mixin.renderers;

import com.arzh.vexor.cullforge.states.ItemRendererStates;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = ItemRenderer.class, priority = 1100)
public class ItemRenderer_faceCullingMixin {

    @WrapOperation(
            method = "renderModelLists",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/resources/model/BakedModel;getQuads("
                            + "Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/core/Direction;Lnet/minecraft/util/RandomSource;)Ljava/util/List;"
            )
    )
    private List<BakedQuad> cullforge$filterToPublishedFaces(BakedModel model, BlockState state,
                                                             Direction side, RandomSource random,
                                                             Operation<List<BakedQuad>> original) {
        List<BakedQuad> quads = original.call(model, state, side, random);
        Direction[] allowed = ItemRendererStates.DIRECTIONS;
        if (allowed == null) {
            return quads;
        }
        return quads.stream()
                .filter(quad -> {
                    for (Direction face : allowed) {
                        if (quad.getDirection() == face) {
                            return true;
                        }
                    }
                    return false;
                })
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }
}
