package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import net.minecraft.server.packs.resources.SimpleReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Lets a modpack force the profiled (debug) reload path from the command line
 * via {@code -Dmajium.fixes.debugReloader=true}, without turning it off when
 * the game already asked for it.
 */
@Mixin(SimpleReloadInstance.class)
public class SimpleReloadInstanceMixin {
    private static final boolean VEXOR$FORCE_PROFILED_RELOAD =
            Boolean.getBoolean("majium.fixes.debugReloader");

    @ModifyVariable(method = "create", at = @At("HEAD"), argsOnly = true)
    private static boolean vexor$applyReloadOverride(boolean profiled) {
        return profiled || VEXOR$FORCE_PROFILED_RELOAD;
    }
}
