package com.arzh.vexor.cullforge.api.model;

import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public interface ExtendedUnbakedModel {
    default void cullforge$setCullShapeElements(List<CullShapeElement> cullShapeElements) {
    }

    default List<CullShapeElement> cullforge$getCullShapeElements(ResourceLocation id) {
        return List.of();
    }

    default void cullforge$setUseModelShape(boolean useModelShape) {
    }

    default boolean cullforge$getUseModelShape(ResourceLocation id) {
        return false;
    }

    default BlockElementFace cullforge$modifyElementFace(BlockElementFace elementFace) {
        return elementFace;
    }
}
