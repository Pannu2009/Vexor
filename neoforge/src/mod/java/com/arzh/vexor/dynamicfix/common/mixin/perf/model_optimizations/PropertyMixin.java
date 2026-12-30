package com.arzh.vexor.dynamicfix.common.mixin.perf.model_optimizations;

import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Property names are interned at construction, which makes identity
 * comparison of names (and value classes) a correct, cheap equality test.
 */
@Mixin(Property.class)
public class PropertyMixin {
    @Shadow
    @Final
    private String name;

    @Shadow
    @Final
    private Class clazz;

    @ModifyVariable(method = "<init>", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static String dynamicfix$internName(String name) {
        return name.intern();
    }

    /**
     * @author Vexor DynamicFix
     * @reason Names are interned above, so reference equality decides equality.
     */
    @Overwrite(remap = false)
    public boolean equals(Object other) {
        if (other == this) {
            return true;
        }
        if (!(other instanceof Property<?> property)) {
            return false;
        }
        //noinspection StringEquality
        return this.clazz == property.getValueClass() && this.name == property.getName();
    }
}
