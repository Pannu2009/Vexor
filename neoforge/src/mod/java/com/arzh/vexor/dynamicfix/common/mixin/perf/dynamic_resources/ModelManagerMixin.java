package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IExtendedModelBakery;
import com.arzh.vexor.dynamicfix.duck.IExtendedModelManager;
import com.arzh.vexor.dynamicfix.util.CacheUtil;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Maps;
import com.llamalad7.mixinextras.sugar.Local;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.AtlasSet;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Block models and blockstate definitions are exposed as lazy maps: entries
 * parse on first access (with a short-lived cache) instead of all upfront
 * during reload. Baking every block state is skipped for the same reason.
 */
@Mixin(ModelManager.class)
@ClientOnlyMixin
public class ModelManagerMixin implements IExtendedModelManager {
    @Shadow
    private Map<ResourceLocation, BakedModel> bakedRegistry;

    @Unique
    private Runnable dynamicfix$bakeryTicker = () -> {
    };

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$ensureBakedRegistry(CallbackInfo ci) {
        if (this.bakedRegistry == null) {
            this.bakedRegistry = new HashMap<>();
        }
    }

    @ModifyArg(method = "loadBlockModels",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;thenCompose(Ljava/util/function/Function;)Ljava/util/concurrent/CompletableFuture;",
                    ordinal = 0),
            index = 0)
    private static Function<Map<ResourceLocation, Resource>, ? extends CompletionStage<Map<ResourceLocation, BlockModel>>>
    dynamicfix$deferBlockModels(
            Function<Map<ResourceLocation, Resource>, ? extends CompletionStage<Map<ResourceLocation, BlockModel>>> originalStage,
            @Local(ordinal = 0, argsOnly = true) ResourceManager manager) {
        return resources -> {
            Map<ResourceLocation, Resource> snapshot = Map.copyOf(resources);
            BlockModel missing = BlockModel.fromString(ModelBakery.MISSING_MODEL_MESH);
            var parsed = CacheUtil.<ResourceLocation, BlockModel>simpleCacheForLambda(
                    location -> dynamicfix$readBlockModel(manager, snapshot, location, missing), 100L);
            return CompletableFuture.completedFuture(
                    Maps.asMap(snapshot.keySet(), parsed::getUnchecked));
        };
    }

    @Redirect(method = "reload",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/resources/model/ModelManager;loadBlockStates(Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>>
    dynamicfix$deferBlockStates(ResourceManager manager, Executor executor) {
        var parsed = CacheUtil.<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>simpleCacheForLambda(
                location -> dynamicfix$readBlockState(manager, location), 100L);
        Set<ResourceLocation> locations = Set.copyOf(
                BlockStateModelLoader.BLOCKSTATE_LISTER.listMatchingResourceStacks(manager).keySet());
        return CompletableFuture.completedFuture(Maps.asMap(locations, parsed::getUnchecked));
    }

    @Redirect(method = "loadModels",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/StateDefinition;getPossibleStates()Lcom/google/common/collect/ImmutableList;"))
    private ImmutableList<BlockState> dynamicfix$skipStateEnumeration(
            StateDefinition<Block, BlockState> definition) {
        // States bake on demand, so the reload loop has nothing to iterate.
        return ImmutableList.of();
    }

    /** Parses one model resource; null means "empty stream", failures yield the missing model. */
    @Unique
    private static BlockModel dynamicfix$parseModel(
            Resource resource, ResourceLocation location, BlockModel missing) {
        try (var stream = resource.open()) {
            if (stream.available() == 0) {
                return null;
            }
            try (BufferedReader reader =
                         new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                return BlockModel.fromStream(reader);
            }
        } catch (Exception failure) {
            DynamicFix.LOGGER.error("Couldn't load model {}, substituting missing", location, failure);
            return missing;
        }
    }

    @Unique
    private static BlockModel dynamicfix$readBlockModel(ResourceManager manager,
            Map<ResourceLocation, Resource> resources, ResourceLocation location, BlockModel missing) {
        Resource resource = resources.get(location);
        if (resource == null) {
            return null;
        }
        BlockModel model = dynamicfix$parseModel(resource, location, missing);
        if (model == null) {
            // Some mods hand out single-use streams; a fresh lookup through the
            // resource manager gets a readable copy.
            var fresh = manager.getResource(location);
            if (fresh.isPresent()) {
                model = dynamicfix$parseModel(fresh.get(), location, missing);
            }
        }
        return model != null ? model : missing;
    }

    @Unique
    private List<BlockStateModelLoader.LoadedJson> dynamicfix$readBlockState(
            ResourceManager manager, ResourceLocation location) {
        List<BlockStateModelLoader.LoadedJson> loaded = new ArrayList<>();
        for (Resource resource : manager.getResourceStack(location)) {
            try (BufferedReader reader = resource.openAsReader()) {
                loaded.add(new BlockStateModelLoader.LoadedJson(
                        resource.sourcePackId(), GsonHelper.parse(reader)));
            } catch (Exception failure) {
                DynamicFix.LOGGER.error("Couldn't load blockstate {} from pack {}",
                        location, resource.sourcePackId(), failure);
            }
        }
        return loaded;
    }

    @Inject(method = "loadModels", at = @At("RETURN"))
    private void dynamicfix$captureBakeryTicker(ProfilerFiller profiler,
            Map<ResourceLocation, AtlasSet.StitchResult> atlases, ModelBakery bakery,
            CallbackInfoReturnable<?> cir) {
        this.dynamicfix$bakeryTicker = ((IExtendedModelBakery) bakery)::dynamicfix$tick;
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private void dynamicfix$finishBakery(@Coerce Object reloadState, ProfilerFiller profiler,
            CallbackInfo ci, @Local(ordinal = 0) ModelBakery bakery) {
        ((IExtendedModelBakery) bakery).dynamicfix$finishLoading();
    }

    @Override
    public void dynamicfix$tick() {
        this.dynamicfix$bakeryTicker.run();
    }
}
