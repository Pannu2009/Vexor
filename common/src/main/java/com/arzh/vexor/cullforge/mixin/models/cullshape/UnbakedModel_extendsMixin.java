package com.arzh.vexor.cullforge.mixin.models.cullshape;

import com.arzh.vexor.cullforge.api.model.ExtendedUnbakedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import org.spongepowered.asm.mixin.Mixin;

// Every unbaked model carries the cull-shape extension API.
@Mixin(UnbakedModel.class)
public interface UnbakedModel_extendsMixin extends ExtendedUnbakedModel {
}
