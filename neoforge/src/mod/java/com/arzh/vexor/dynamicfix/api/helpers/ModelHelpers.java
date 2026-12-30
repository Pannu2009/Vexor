package com.arzh.vexor.dynamicfix.api.helpers;

import com.arzh.vexor.dynamicfix.dynamicresources.ModelBakeryHelpers;
import com.arzh.vexor.dynamicfix.util.DynamicMap;
import com.google.common.collect.ImmutableList;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

import java.util.Map;
import java.util.function.BiFunction;

/** Compatibility helpers exposed for other mods integrating with DynamicFix. */
@SuppressWarnings("unused")
public final class ModelHelpers {

    /** All block states whose model location is {@code location}; empty for an unknown block. */
    public static ImmutableList<BlockState> getBlockStateForLocation(ModelResourceLocation location) {
        var block = BuiltInRegistries.BLOCK.getOptional(location.id());
        return block.isPresent()
                ? getBlockStateForLocation(block.get().getStateDefinition(), location)
                : ImmutableList.of();
    }

    /** As above, for callers that already hold the block's state definition. */
    public static ImmutableList<BlockState> getBlockStateForLocation(
            StateDefinition<Block, BlockState> definition, ModelResourceLocation location) {
        return ModelBakeryHelpers.getBlockStatesForMRL(definition, location);
    }

    /**
     * A map-like view over top-level baked models. Lookups resolve through
     * {@code modelGetter} at the identity rotation instead of a stored table.
     */
    public static Map<ResourceLocation, BakedModel> createFakeTopLevelMap(
            BiFunction<ResourceLocation, ModelState, BakedModel> modelGetter) {
        return new DynamicMap<>(ResourceLocation.class,
                location -> modelGetter.apply(location, BlockModelRotation.X0_Y0));
    }

    /** Not yet implemented; kept so the public signature stays stable. */
    public static ModelBaker adaptBakery(ModelBakery bakery) {
        throw new UnsupportedOperationException("TODO");
    }
}
