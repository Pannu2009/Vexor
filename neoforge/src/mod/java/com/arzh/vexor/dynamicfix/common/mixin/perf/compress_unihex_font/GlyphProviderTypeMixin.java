package com.arzh.vexor.dynamicfix.common.mixin.perf.compress_unihex_font;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.render.font.LazyGlyphProvider;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.client.gui.font.providers.GlyphProviderType;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Routes unihex font definitions through a lazily-decoding provider so the
 * (large) glyph data is only materialised when actually needed.
 */
@Mixin(GlyphProviderType.class)
@ClientOnlyMixin
public class GlyphProviderTypeMixin {

    @ModifyExpressionValue(
            method = "<clinit>",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETSTATIC,
                    target = "Lnet/minecraft/client/gui/font/providers/UnihexProvider$Definition;CODEC:Lcom/mojang/serialization/MapCodec;"))
    private static MapCodec<? extends GlyphProviderDefinition> dynamicfix$deferUnihex(
            MapCodec<? extends GlyphProviderDefinition> codec) {
        return LazyGlyphProvider.wrap(codec);
    }
}
