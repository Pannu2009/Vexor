package com.arzh.vexor.dynamicfix.chunk;

import net.minecraft.world.level.chunk.Palette;

/** Duck interface exposing the palette a paletted container currently uses. */
public interface ExtendedPalettedContainer<T> {
    Palette<T> dynamicfix$getPalette();
}
