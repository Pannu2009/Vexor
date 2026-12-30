package com.arzh.vexor.dynamicfix.common.mixin.bugfix.concurrency;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.neoforge.init.DynamicFixForge;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Reload listeners registered from a worker thread race the reload machinery
 * and crash at random. Once registry events have fired, a late registration
 * against the client's own resource manager is moved onto the client thread
 * instead of being allowed to corrupt the listener list.
 */
@Mixin(ReloadableResourceManager.class)
@ClientOnlyMixin
public abstract class ReloadableResourceManagerMixin {
    @Shadow
    @Final
    private PackType type;

    @Shadow
    public abstract void registerReloadListener(PreparableReloadListener listener);

    @WrapMethod(method = "registerReloadListener")
    private void dynamicfix$guardRegistrationThread(PreparableReloadListener listener, Operation<Void> original) {
        Minecraft client = Minecraft.getInstance();
        boolean lateClientRegistration = DynamicFixForge.registryEventsFired
                && this.type == PackType.CLIENT_RESOURCES
                && (Object) this == client.getResourceManager()
                && !client.isSameThread();
        if (!lateClientRegistration) {
            original.call(listener);
            return;
        }
        DynamicFix.LOGGER.error(
                "A mod registered a reload listener from the wrong thread. "
                        + "That can crash the game at random, so the registration was deferred "
                        + "to the client thread; please report it to that mod's author.",
                new Exception("registerReloadListener called on wrong thread"));
        // Re-entering through the shadowed method on the client thread passes
        // the guard above. The listener may end up unused, which is still
        // preferable to a data race.
        client.tell(() -> this.registerReloadListener(listener));
    }
}
