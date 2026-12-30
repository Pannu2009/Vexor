package com.arzh.vexor.chronicextra.mixin;

import com.arzh.vexor.chronicextra.gui.ChronicExtraScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Video Settings button opens ChronicExtra. Own code. */
@Mixin(OptionsScreen.class)
public abstract class ChronicExtraOptionsMixin extends Screen {
    protected ChronicExtraOptionsMixin(Component title) { super(title); }
    @Dynamic
    @Inject(method = "lambda$init$2()Lnet/minecraft/client/gui/screens/Screen;", require = 0, at = @At("HEAD"), cancellable = true)
    private void vexor$chronicExtra(CallbackInfoReturnable<Screen> ci) {
        ci.setReturnValue(ChronicExtraScreen.create(this));
    }
}
