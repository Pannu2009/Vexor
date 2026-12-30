package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_dfu;

import com.arzh.vexor.dynamicfix.dfu.DFUBlaster;
import com.mojang.datafixers.DataFixer;
import com.mojang.serialization.Dynamic;
import net.minecraft.util.datafix.DataFixTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The data fixer is built lazily; the first real upgrade request is the
 * signal to kick that construction off before it is actually needed.
 */
@Mixin(DataFixTypes.class)
public class DataFixTypesMixin {

    @Inject(method = "update(Lcom/mojang/datafixers/DataFixer;Lcom/mojang/serialization/Dynamic;II)Lcom/mojang/serialization/Dynamic;",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/datafixers/DataFixer;update(Lcom/mojang/datafixers/DSL$TypeReference;Lcom/mojang/serialization/Dynamic;II)Lcom/mojang/serialization/Dynamic;"))
    private void dynamicfix$wakeFixerOnUpgrade(DataFixer fixer, Dynamic<?> input,
                                               int fromVersion, int toVersion,
                                               CallbackInfoReturnable<Dynamic<?>> cir) {
        if (fromVersion < toVersion) {
            DFUBlaster.kick();
        }
    }
}
