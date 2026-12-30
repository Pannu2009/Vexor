package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.blockstate.StateCullingShapeCache;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.mixin.accessors.BlockModelShaperAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class Minecraft_managersMixin {

    @Shadow
    @Final
    private BlockRenderDispatcher blockRenderer;

    @Shadow
    @Final
    private ModelManager modelManager;

    @Shadow
    @Final
    private ReloadableResourceManager resourceManager;

    @Inject(
            method = "<init>",
            at = @At(
                    value = "NEW",
                    target = "net/minecraft/client/resources/model/ModelManager",
                    shift = At.Shift.AFTER
            )
    )
    private void cullforge$publishModelManager(GameConfig args, CallbackInfo ci) {
        CullForge.bakedModelManager = this.modelManager;
    }

    @Inject(
            method = "<init>",
            at = @At(
                    value = "NEW",
                    target = "net/minecraft/client/renderer/LevelRenderer",
                    shift = At.Shift.BEFORE
            )
    )
    private void cullforge$publishBlockRenderer(GameConfig args, CallbackInfo ci) {
        CullForge.blockRenderManager = this.blockRenderer;

        this.resourceManager.registerReloadListener((ResourceManagerReloadListener) manager -> {
            for (var state : Block.BLOCK_STATE_REGISTRY) {
                ((StateCullingShapeCache) state).cullforge$initShapeCache();
            }
        });

        this.resourceManager.registerReloadListener((ResourceManagerReloadListener) manager -> {
            var shaper = (BlockModelShaperAccessor) CullForge.blockRenderManager.getBlockModelShaper();
            shaper.getModels().forEach((state, model) -> {
                if (state.canOcclude()) {
                    return;
                }
                try {
                    ((BakedOpacity) model).cullforge$resetTranslucencyCache(state);
                } catch (Throwable ignored) {
                    // A foreign model must not break resource reloads.
                }
            });
        });
    }
}
