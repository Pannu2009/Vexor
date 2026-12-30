package com.arzh.vexor.dynamicfix.api.entrypoint;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;

/** Optional client-side hooks other code can implement to observe dynamic resources. */
public interface DynamicFixClientIntegration {

    /** Called whenever dynamic resources are switched on or off. */
    default void onDynamicResourcesStatusChange(boolean enabled) {
    }

    /** May substitute a different baked model; by default the loaded one is kept. */
    default BakedModel onBakedModelLoad(ModelResourceLocation location, UnbakedModel baseModel,
                                        BakedModel originalModel, ModelState state,
                                        ModelBakery bakery, ModelBakery.TextureGetter textureGetter) {
        return originalModel;
    }
}
