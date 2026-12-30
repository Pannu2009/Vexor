package com.arzh.vexor.cullforge.mixin.models;

import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import net.minecraft.client.resources.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;

// Every baked model carries the opacity API; concrete model mixins
// override the defaults where they have real data.
@Mixin(BakedModel.class)
public interface BakedModel_extendsMixin extends BakedOpacity {
}
