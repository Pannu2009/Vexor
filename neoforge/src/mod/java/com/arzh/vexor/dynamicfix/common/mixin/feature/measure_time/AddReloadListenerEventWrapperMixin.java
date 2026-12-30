package com.arzh.vexor.dynamicfix.common.mixin.feature.measure_time;

import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * NeoForge wraps state-aware reload listeners, which hides the real listener
 * behind a generic name in reload profiling. Reporting the wrapped class name
 * makes each entry identifiable.
 */
@Mixin(targets = "net/neoforged/neoforge/event/AddReloadListenerEvent$WrappedStateAwareListener")
public abstract class AddReloadListenerEventWrapperMixin implements PreparableReloadListener {
    @Shadow
    @Final
    private PreparableReloadListener wrapped;

    @Override
    public String getName() {
        return wrapped.getClass().getName();
    }
}
