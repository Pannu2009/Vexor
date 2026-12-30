package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.DynamicFixClient;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.api.entrypoint.DynamicFixClientIntegration;
import com.arzh.vexor.dynamicfix.duck.IBlockStateModelLoader;
import com.arzh.vexor.dynamicfix.duck.IExtendedModelBakery;
import com.arzh.vexor.dynamicfix.util.DynamicOverridableMap;
import com.arzh.vexor.dynamicfix.util.ForwardingInclDefaultsMap;
import com.arzh.vexor.dynamicfix.util.LRUMap;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Turns the bakery into a lazy one. Startup only registers the models the
 * game asks for up front; everything else is loaded and baked the first time
 * something looks it up, through the map views installed here. All of that
 * work is serialised on one lock, and a periodic sweep trims the caches back
 * to a bounded size while keeping the startup set permanent.
 */
@Mixin(ModelBakery.class)
@ClientOnlyMixin
public abstract class ModelBakeryMixin implements IExtendedModelBakery {
    @Unique
    private static final boolean TRACE_LOADS = Boolean.getBoolean("vexor.fixes.debugDynamicModelLoading");
    @Unique
    private static final int CACHE_LIMIT = 1000;

    @Shadow
    @Final
    public static ModelResourceLocation MISSING_MODEL_VARIANT;
    @Shadow
    @Final
    public static FileToIdConverter MODEL_LISTER;

    @Shadow
    @Final
    private UnbakedModel missingModel;
    @Shadow
    @Final
    private Map<ResourceLocation, BlockModel> modelResources;
    @Shadow
    @Mutable
    @Final
    private Map<ModelResourceLocation, BakedModel> bakedTopLevelModels;
    @Shadow
    @Mutable
    @Final
    public Map<ModelResourceLocation, UnbakedModel> topLevelModels;
    @Shadow
    @Mutable
    @Final
    private Map<ResourceLocation, UnbakedModel> unbakedCache;
    @Shadow
    @Mutable
    @Final
    public Map<ModelBakery.BakedCacheKey, BakedModel> bakedCache;

    @Shadow
    abstract UnbakedModel getModel(ResourceLocation location);

    @Shadow
    protected abstract void loadItemModelAndDependencies(ResourceLocation location);

    @Shadow
    protected abstract void registerModelAndLoadDependencies(ModelResourceLocation location, UnbakedModel model);

    @Shadow(aliases = "lambda$bakeModels$6")
    protected abstract void method_61072(ModelBakery.TextureGetter getter,
                                         ModelResourceLocation location, UnbakedModel model);

    @Unique
    private final ReentrantLock dynamicfix$lock = new ReentrantLock();
    @Unique
    private final Set<ModelResourceLocation> dynamicfix$loadingNow = new HashSet<>();
    @Unique
    private final Map<ModelResourceLocation, BakedModel> dynamicfix$bakedView =
            new DynamicOverridableMap<>(ModelResourceLocation.class, this::dynamicfix$bakeOnDemand);

    @Unique
    private BlockStateModelLoader dynamicfix$blockStateLoader;
    @Unique
    private ModelBakery.TextureGetter dynamicfix$textureGetter;
    @Unique
    private BakedModel dynamicfix$bakedMissing;
    @Unique
    private LRUMap<ModelResourceLocation, UnbakedModel> dynamicfix$rawTopLevel;
    @Unique
    private boolean dynamicfix$initialLoad = true;
    @Unique
    private int dynamicfix$ticks;

    // ------------------------------------------------------------------ setup

    /**
     * Hooked on the missing-model constant, which is read while the bakery is
     * still being constructed: a convenient point where every cache map
     * already exists and can be swapped for a bounded one.
     */
    @ModifyExpressionValue(method = "<init>",
            at = @At(value = "CONSTANT", args = "stringValue=missing_model"))
    private String dynamicfix$swapInBoundedCaches(String original) {
        unbakedCache = new LRUMap<>(unbakedCache);
        bakedCache = new LRUMap<>(bakedCache);
        bakedTopLevelModels = new LRUMap<>(bakedTopLevelModels);

        LRUMap<ModelResourceLocation, UnbakedModel> raw = new LRUMap<>(topLevelModels);
        dynamicfix$rawTopLevel = raw;
        // Outside code reads this map directly to find another blockstate's
        // model, so reads must load on demand rather than only hit the cache.
        topLevelModels = new ForwardingInclDefaultsMap<ModelResourceLocation, UnbakedModel>() {
            @Override
            protected Map<ModelResourceLocation, UnbakedModel> delegate() {
                return raw;
            }

            @Override
            public UnbakedModel get(Object key) {
                UnbakedModel found = raw.get(key);
                if (found == null && key instanceof ModelResourceLocation location) {
                    dynamicfix$loadUnbakedModelDynamic(location);
                    found = raw.get(location);
                }
                return found;
            }

            @Override
            public UnbakedModel getOrDefault(Object key, UnbakedModel fallback) {
                UnbakedModel found = get(key);
                return found != null ? found : fallback;
            }
        };
        return original;
    }

    /** Captures the blockstate loader for later single-block loads. */
    @WrapOperation(method = "<init>",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/resources/model/BlockStateModelLoader;loadAllBlockStates()V"))
    private void dynamicfix$captureBlockStateLoader(BlockStateModelLoader loader, Operation<Void> original) {
        dynamicfix$blockStateLoader = loader;
        original.call(loader);
    }

    /** Item models are not pre-registered; they load when first requested. */
    @Redirect(method = "<init>",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/DefaultedRegistry;keySet()Ljava/util/Set;"))
    private Set<?> dynamicfix$skipItemPreload(DefaultedRegistry<?> registry) {
        return Collections.emptySet();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$pinStartupModels(BlockColors blockColors, ProfilerFiller profiler,
                                             Map<?, ?> first, Map<?, ?> second, CallbackInfo ci) {
        dynamicfix$rawTopLevel.setPermanentEntries(new ObjectOpenHashSet<>(dynamicfix$rawTopLevel.keySet()));
        DynamicFix.LOGGER.info(
                "Dynamic model bakery loading finished, with {} permanent top level models",
                dynamicfix$rawTopLevel.size());
    }

    @Inject(method = "bakeModels", at = @At("HEAD"))
    private void dynamicfix$bakeMissingFirst(ModelBakery.TextureGetter getter, CallbackInfo ci) {
        dynamicfix$textureGetter = getter;
        UnbakedModel missing = Objects.requireNonNull(dynamicfix$rawTopLevel.get(MISSING_MODEL_VARIANT));
        method_61072(getter, MISSING_MODEL_VARIANT, missing);
        dynamicfix$bakedMissing = bakedTopLevelModels.get(MISSING_MODEL_VARIANT);
    }

    @Inject(method = "bakeModels", at = @At("RETURN"))
    private void dynamicfix$pinStartupBakedModels(ModelBakery.TextureGetter getter, CallbackInfo ci) {
        @SuppressWarnings("unchecked")
        LRUMap<ModelResourceLocation, BakedModel> baked =
                (LRUMap<ModelResourceLocation, BakedModel>) bakedTopLevelModels;
        baked.setPermanentEntries(new ObjectOpenHashSet<>(bakedTopLevelModels.keySet()));
        DynamicFix.LOGGER.info(
                "Dynamic model bakery initial baking finished, with {} permanent top level baked models",
                bakedTopLevelModels.size());
    }

    // ------------------------------------------------------------- lazy loads

    @Override
    public UnbakedModel dynamicfix$loadUnbakedModelDynamic(ModelResourceLocation location) {
        if (location.equals(MISSING_MODEL_VARIANT)) {
            return missingModel;
        }
        return dynamicfix$underLock(() -> {
            UnbakedModel cached = dynamicfix$rawTopLevel.get(location);
            if (cached != null) {
                return cached;
            }
            if (!dynamicfix$loadingNow.add(location)) {
                // Already being loaded further up this call stack; nothing to hand out yet.
                return null;
            }
            try {
                if (TRACE_LOADS) {
                    DynamicFix.LOGGER.info("Loading model {}", location);
                }
                return dynamicfix$loadUncached(location);
            } finally {
                dynamicfix$loadingNow.remove(location);
            }
        });
    }

    @Unique
    private UnbakedModel dynamicfix$loadUncached(ModelResourceLocation location) {
        String variant = location.variant();
        switch (variant) {
            case "inventory" -> loadItemModelAndDependencies(location.id());
            case "fabric_resource", "standalone" -> {
                // Only register when the model file really exists; some mods
                // use a null result here to decide on a fallback model.
                if (!modelResources.containsKey(MODEL_LISTER.idToFile(location.id()))) {
                    return null;
                }
                registerModelAndLoadDependencies(location, getModel(location.id()));
            }
            default -> ((IBlockStateModelLoader) dynamicfix$blockStateLoader).loadSpecificBlock(location);
        }
        return dynamicfix$rawTopLevel.getOrDefault(location, missingModel);
    }

    @Unique
    private BakedModel dynamicfix$bakeOnDemand(ModelResourceLocation location) {
        if (location.equals(MISSING_MODEL_VARIANT)) {
            return dynamicfix$bakedMissing;
        }
        return dynamicfix$underLock(() -> {
            BakedModel alreadyBaked = bakedTopLevelModels.get(location);
            if (alreadyBaked != null) {
                return alreadyBaked;
            }
            UnbakedModel prototype = dynamicfix$loadUnbakedModelDynamic(location);
            if (prototype == null) {
                return null; // the model legitimately does not exist
            }
            if (prototype == missingModel) {
                return dynamicfix$bakedMissing;
            }
            return dynamicfix$bakeAndNotify(location, prototype);
        });
    }

    @Unique
    private BakedModel dynamicfix$bakeAndNotify(ModelResourceLocation location, UnbakedModel prototype) {
        prototype.resolveParents(this::getModel);
        if (TRACE_LOADS) {
            DynamicFix.LOGGER.info("Baking model {}", location);
        }
        method_61072(dynamicfix$textureGetter, location, prototype);
        BakedModel baked = bakedTopLevelModels.remove(location);
        if (baked == null) {
            DynamicFix.LOGGER.error("Failed to load model " + location);
            baked = dynamicfix$bakedMissing;
        }
        for (DynamicFixClientIntegration integration : DynamicFixClient.CLIENT_INTEGRATIONS) {
            try {
                baked = integration.onBakedModelLoad(location, prototype, baked,
                        BlockModelRotation.X0_Y0, (ModelBakery) (Object) this, dynamicfix$textureGetter);
            } catch (RuntimeException failure) {
                DynamicFix.LOGGER.error("Exception encountered running dynamic resources integration", failure);
            }
        }
        return baked;
    }

    @WrapMethod(method = "getModel")
    private UnbakedModel dynamicfix$serialiseGetModel(ResourceLocation location, Operation<UnbakedModel> original) {
        return dynamicfix$underLock(() -> original.call(location));
    }

    @Unique
    private <T> T dynamicfix$underLock(Supplier<T> work) {
        dynamicfix$lock.lock();
        try {
            return work.get();
        } finally {
            dynamicfix$lock.unlock();
        }
    }

    // --------------------------------------------------------------- lifecycle

    @Override
    public UnbakedModel dynamicfix$getMissingModel() {
        return missingModel;
    }

    @Override
    public void dynamicfix$finishLoading() {
        dynamicfix$initialLoad = false;
    }

    @Override
    public void dynamicfix$tick() {
        if (dynamicfix$initialLoad) {
            return;
        }
        if (++dynamicfix$ticks % 200 != 0) {
            return;
        }
        if (dynamicfix$lock.tryLock()) {
            try {
                dynamicfix$trimCaches();
            } finally {
                dynamicfix$lock.unlock();
            }
        }
    }

    @Unique
    private void dynamicfix$trimCaches() {
        dynamicfix$trim(unbakedCache, "unbaked cache");
        dynamicfix$trim(bakedCache, "baked cache");
        dynamicfix$trim(dynamicfix$rawTopLevel, "top level models");
        dynamicfix$trim(bakedTopLevelModels, "baked top level models");
    }

    @Unique
    private void dynamicfix$trim(Map<?, ?> cache, String label) {
        try {
            ((LRUMap<?, ?>) cache).dropEntriesToMeetSize(CACHE_LIMIT);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Exception dropping entries in " + label, failure);
        }
    }

    @Overwrite
    public Map<ModelResourceLocation, BakedModel> getBakedTopLevelModels() {
        return dynamicfix$bakedView;
    }

    @Override
    public ReentrantLock dynamicfix$getLock() {
        return dynamicfix$lock;
    }
}
