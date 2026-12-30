package com.arzh.vexor.swiftdraw.neoforge.injection.mixins.hud_batching.compat.irons_spellbooks;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnresolvedMixinReference")
@Mixin(targets = "io.redspace.ironsspellbooks.gui.overlays.SpellBarOverlay", remap = false)
@Pseudo
public abstract class MixinIronsSpellbooks_SpellBarOverlay {

    // The icon lookup runs per spell; only the first one needs a flush.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getSpellIconResource()Lnet/minecraft/resources/ResourceLocation;"), remap = true)
    private void swiftdraw$flushOnce(CallbackInfo ci, @Local(argsOnly = true) GuiGraphics graphics, @Share("hasDrawn") LocalBooleanRef hasDrawn) {
        if (SwiftDraw.runtimeConfig.hud_batching && !hasDrawn.get()) {
            hasDrawn.set(true);
            graphics.flush();
        }
    }
}
