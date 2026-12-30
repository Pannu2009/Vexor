package com.arzh.vexor.dynamicfix.common.mixin.safety;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Render layers must be added on the client thread; calls from elsewhere are
 * logged and re-queued onto it instead of corrupting renderer state.
 */
@Mixin(LivingEntityRenderer.class)
@ClientOnlyMixin
public abstract class LivingEntityRendererMixin<T extends Entity, M extends EntityModel<T>> {

    @Shadow
    public abstract boolean addLayer(RenderLayer<T, M> layer);

    @WrapMethod(method = "addLayer")
    private boolean dynamicfix$marshalLayerAdd(RenderLayer<T, M> layer, Operation<Boolean> original) {
        Minecraft client = Minecraft.getInstance();
        if (client.isSameThread()) {
            return original.call(layer);
        }
        DynamicFix.LOGGER.error("LivingEntityRenderer.addLayer called on wrong thread", new Exception());
        client.tell(() -> this.addLayer(layer));
        return true;
    }
}
