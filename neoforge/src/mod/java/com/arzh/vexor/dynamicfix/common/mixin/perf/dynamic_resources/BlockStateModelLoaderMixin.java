package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.duck.IBlockStateModelLoader;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.ReferenceObjectImmutablePair;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.model.BlockModelDefinition;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Loads blockstate models on demand: the bulk pass is skipped, single blocks
 * can be pulled in later, and repeated parse/predicate work is memoised.
 */
@Mixin(BlockStateModelLoader.class)
@ClientOnlyMixin
public abstract class BlockStateModelLoaderMixin implements IBlockStateModelLoader {
    @Shadow
    protected abstract void loadBlockStateDefinitions(ResourceLocation id,
                                                        StateDefinition<Block, BlockState> definition);

    @Shadow
    @Mutable
    @Final
    private Object2IntMap<BlockState> modelGroups;

    @Unique
    private ImmutableList<BlockState> dynamicfix$stateSubset;

    @Unique
    private final Cache<ReferenceObjectImmutablePair<BlockStateModelLoader.LoadedJson, ResourceLocation>,
            BlockModelDefinition> dynamicfix$parsedDefinitions = CacheBuilder.newBuilder()
            .maximumSize(100)
            .build();

    @Unique
    private static final Cache<Pair<StateDefinition<Block, BlockState>, String>, Predicate<BlockState>>
            dynamicfix$statePredicates = CacheBuilder.newBuilder()
            .maximumSize(100)
            .build();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$guardModelGroups(Map<?, ?> ignoredMap, ProfilerFiller ignoredProfiler,
                                               UnbakedModel ignoredFallback, BlockColors ignoredColors,
                                               BiConsumer<?, ?> ignoredSink, CallbackInfo ci) {
        this.modelGroups = Object2IntMaps.synchronize(this.modelGroups);
    }

    @Override
    public void loadSpecificBlock(ModelResourceLocation location) {
        BuiltInRegistries.BLOCK.getOptional(location.id()).ifPresent(block -> {
            try {
                // Loading the whole definition and letting eviction trim extras
                // measured cheaper than filtering states up front.
                this.loadBlockStateDefinitions(location.id(), block.getStateDefinition());
            } finally {
                this.dynamicfix$stateSubset = null;
            }
        });
    }

    @Redirect(method = "loadAllBlockStates", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/DefaultedRegistry;iterator()Ljava/util/Iterator;"))
    private Iterator<?> dynamicfix$skipBulkPass(DefaultedRegistry<?> registry) {
        return Collections.emptyIterator();
    }

    @Redirect(method = "loadBlockStateDefinitions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/StateDefinition;getPossibleStates()Lcom/google/common/collect/ImmutableList;"))
    private ImmutableList<BlockState> dynamicfix$statesToLoad(StateDefinition<Block, BlockState> definition) {
        ImmutableList<BlockState> subset = this.dynamicfix$stateSubset;
        return subset != null ? subset : definition.getPossibleStates();
    }

    @WrapOperation(method = "loadBlockStateDefinitions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/model/BlockStateModelLoader$LoadedJson;parse(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/renderer/block/model/BlockModelDefinition$Context;)Lnet/minecraft/client/renderer/block/model/BlockModelDefinition;"))
    private BlockModelDefinition dynamicfix$parseOnce(BlockStateModelLoader.LoadedJson json,
                                                        ResourceLocation blockStateId,
                                                        BlockModelDefinition.Context context,
                                                        Operation<BlockModelDefinition> parse) {
        try {
            return this.dynamicfix$parsedDefinitions.get(
                    ReferenceObjectImmutablePair.of(json, blockStateId),
                    () -> parse.call(json, blockStateId, context));
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure);
        }
    }

    @WrapMethod(method = "predicate")
    private static Predicate<BlockState> dynamicfix$predicateOnce(
            StateDefinition<Block, BlockState> definition, String properties,
            Operation<Predicate<BlockState>> build) {
        try {
            return dynamicfix$statePredicates.get(Pair.of(definition, properties),
                    () -> build.call(definition, properties));
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure);
        }
    }
}
