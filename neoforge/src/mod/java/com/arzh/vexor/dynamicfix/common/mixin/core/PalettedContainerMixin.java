package com.arzh.vexor.dynamicfix.common.mixin.core;

import com.arzh.vexor.dynamicfix.chunk.ExtendedPalettedContainer;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PalettedContainer.class)
public class PalettedContainerMixin<T> implements ExtendedPalettedContainer<T> {
    @Shadow
    private volatile PalettedContainer.Data<T> data;

    @Override
    public Palette<T> dynamicfix$getPalette() {
        PalettedContainer.Data<T> snapshot = this.data;
        return snapshot.palette();
    }
}
