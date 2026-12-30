package com.arzh.vexor.dynamicfix.common.mixin.perf.reduce_blockstate_cache_rebuilds;

import com.arzh.vexor.dynamicfix.duck.IBlockState;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Blockstate caches are invalidated in bulk whenever tags or similar data
 * reload, but most states are never queried afterwards. Rebuilding is
 * therefore deferred until a cached field is actually read, and then done
 * once, under a lock, with re-entrant reads falling back to the stale cache.
 * Fluid state and random-tick queries take cheaper shortcuts because they
 * are polled heavily.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin extends StateHolder<Block, BlockState> implements IBlockState {
    @Unique
    private static final FluidState DYNAMICFIX_EMPTY_FLUID = Fluids.EMPTY.defaultFluidState();
    @Unique
    private static boolean dynamicfix$rebuilding;

    @Shadow
    private BlockBehaviour.BlockStateBase.Cache cache;
    @Shadow
    private FluidState fluidState;
    @Shadow
    private boolean isRandomlyTicking;
    @Shadow
    @Deprecated
    private boolean legacySolid;

    @Unique
    private volatile boolean dynamicfix$cacheStale;

    protected BlockStateBaseMixin(Block owner,
                                  Reference2ObjectArrayMap<Property<?>, Comparable<?>> properties,
                                  MapCodec<BlockState> codec) {
        super(owner, properties, codec);
    }

    @Shadow
    public abstract void initCache();

    @Shadow
    protected abstract BlockState asState();

    @Override
    public void clearCache() {
        dynamicfix$cacheStale = true;
    }

    @Override
    public boolean isCacheInvalid() {
        return dynamicfix$cacheStale;
    }

    /**
     * Runs {@code rebuild} at most once across all states at a time; a
     * nested call while a rebuild is in progress does nothing, so recursive
     * reads see the previous cache instead of deadlocking or looping.
     */
    @Unique
    private static void dynamicfix$rebuildOnce(Runnable rebuild) {
        synchronized (BlockBehaviour.BlockStateBase.class) {
            if (dynamicfix$rebuilding) {
                return;
            }
            dynamicfix$rebuilding = true;
            try {
                rebuild.run();
            } finally {
                dynamicfix$rebuilding = false;
            }
        }
    }

    @Unique
    private void dynamicfix$rebuildIfStale() {
        if (!dynamicfix$cacheStale) {
            return;
        }
        dynamicfix$rebuildOnce(() -> {
            if (dynamicfix$cacheStale) {
                initCache();
                dynamicfix$cacheStale = false;
            }
        });
    }

    @Redirect(method = "*",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase;cache:Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase$Cache;",
                    ordinal = 0))
    private BlockBehaviour.BlockStateBase.Cache dynamicfix$cacheAfterRebuild(
            BlockBehaviour.BlockStateBase base) {
        dynamicfix$rebuildIfStale();
        return cache;
    }

    @Redirect(method = "*",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase;fluidState:Lnet/minecraft/world/level/material/FluidState;",
                    ordinal = 0),
            require = 0)
    private FluidState dynamicfix$fluidAfterRefresh(BlockBehaviour.BlockStateBase base) {
        // Refreshing just the fluid avoids a full cache rebuild on a field
        // that is polled constantly. A state whose fluid is still the empty
        // default after invalidation gets one re-query; a state that already
        // carries a real fluid keeps it.
        if (dynamicfix$cacheStale && fluidState == DYNAMICFIX_EMPTY_FLUID) {
            dynamicfix$rebuildOnce(() ->
                    fluidState = ((BlockBehaviourInvoker) owner).invokeGetFluidState(asState()));
        }
        return fluidState;
    }

    @Redirect(method = "*",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase;isRandomlyTicking:Z",
                    ordinal = 0))
    private boolean dynamicfix$tickingAfterCheck(BlockBehaviour.BlockStateBase base) {
        return dynamicfix$cacheStale
                ? ((BlockBehaviourInvoker) owner).invokeIsRandomlyTicking(asState())
                : isRandomlyTicking;
    }

    @Redirect(method = "*",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase;legacySolid:Z",
                    ordinal = 0))
    private boolean dynamicfix$solidAfterRebuild(BlockBehaviour.BlockStateBase base) {
        dynamicfix$rebuildIfStale();
        return legacySolid;
    }
}
