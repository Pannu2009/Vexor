package com.arzh.vexor.dynamicfix.common.mixin.perf.compress_unihex_font;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.render.font.CompactUnihexContents;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.bytes.ByteList;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Full-width (16-entry) unihex rows fit the packed representation, so those
 * are returned in compact form instead of the stock contents object.
 */
@Mixin(targets = {"net/minecraft/client/gui/font/providers/UnihexProvider$ShortContents"})
@ClientOnlyMixin
public class UnihexProviderShortContentsMixin {

    @Inject(
            method = "read",
            at = @At(value = "NEW", target = "([S)Lnet/minecraft/client/gui/font/providers/UnihexProvider$ShortContents;"),
            cancellable = true)
    private static void dynamicfix$packFullRow(
            int index, ByteList byteList,
            CallbackInfoReturnable<UnihexProvider.LineData> cir,
            @Local(ordinal = 0) short[] contents) {
        if (contents.length == 16) {
            cir.setReturnValue(new CompactUnihexContents.Shorts(contents));
        }
    }
}
