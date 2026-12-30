package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IExtendedModelManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives the model manager a per-tick hook for cache upkeep. */
@Mixin(Minecraft.class)
@ClientOnlyMixin
public abstract class MinecraftMixin_ModelTicking {
    @Shadow
    public abstract ModelManager getModelManager();

    @Inject(method = "tick", at = @At("RETURN"))
    private void dynamicfix$tickModelCache(CallbackInfo ci) {
        ((IExtendedModelManager) this.getModelManager()).dynamicfix$tick();
    }
}
