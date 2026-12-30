package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IExtendedModelBakery;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.locks.Lock;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Dynamic-resource baking: resolve parents once at the outermost lookup,
 * serialise bake calls on the bakery lock, and load top-level models on demand.
 */
@Mixin(ModelBakery.ModelBakerImpl.class)
@ClientOnlyMixin
public abstract class ModelBakerImplMixin {
    @Shadow
    public abstract UnbakedModel getModel(ResourceLocation location);

    @Shadow(aliases = {"this$0"})
    @Final
    private ModelBakery field_40571;

    @Unique
    private int dynamicfix$lookupDepth;

    @Unique
    private IExtendedModelBakery dynamicfix$bakery() {
        return (IExtendedModelBakery) this.field_40571;
    }

    @Unique
    private BakedModel dynamicfix$underLock(Supplier<BakedModel> bake) {
        Lock lock = dynamicfix$bakery().dynamicfix$getLock();
        lock.lock();
        try {
            return bake.get();
        } finally {
            lock.unlock();
        }
    }

    @ModifyReturnValue(method = "getModel", at = @At("RETURN"))
    private UnbakedModel dynamicfix$resolveParentsOnce(UnbakedModel model) {
        if (++dynamicfix$lookupDepth == 1) {
            try {
                model.resolveParents(this::getModel);
            } catch (Exception failure) {
                DynamicFix.LOGGER.warn("Exception encountered resolving parents", failure);
            }
        }
        dynamicfix$lookupDepth--;
        return model;
    }

    @WrapMethod(method = "bake(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/resources/model/ModelState;)Lnet/minecraft/client/resources/model/BakedModel;")
    private BakedModel dynamicfix$bakeLocked(ResourceLocation location, ModelState transform,
                                             Operation<BakedModel> original) {
        return dynamicfix$underLock(() -> original.call(location, transform));
    }

    /**
     * @author Vexor DynamicFix
     * @reason Top-level models are loaded dynamically; the missing-model
     * sentinel is reported as null, matching the vanilla contract.
     */
    @Overwrite(remap = false)
    public UnbakedModel getTopLevelModel(ModelResourceLocation location) {
        IExtendedModelBakery bakery = dynamicfix$bakery();
        UnbakedModel model = bakery.dynamicfix$loadUnbakedModelDynamic(location);
        return model == bakery.dynamicfix$getMissingModel() ? null : model;
    }

    @WrapMethod(method = "bake(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/resources/model/ModelState;Ljava/util/function/Function;)Lnet/minecraft/client/resources/model/BakedModel;",
            remap = false)
    private BakedModel dynamicfix$bakeLocked(ResourceLocation location, ModelState transform,
                                             Function<Material, TextureAtlasSprite> textureGetter,
                                             Operation<BakedModel> original) {
        return dynamicfix$underLock(() -> original.call(location, transform, textureGetter));
    }
}
