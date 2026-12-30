package com.arzh.vexor.dynamicfix.common.mixin.perf.reduce_blockstate_cache_rebuilds;

import com.arzh.vexor.dynamicfix.blockstate.BlockStateCacheHandler;
import com.google.common.collect.ImmutableList;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppress NeoForge's per-block cache initialisation during bake; caches are
 * invalidated once at the end and rebuilt lazily on first use instead.
 */
@Mixin(targets = {"net/neoforged/neoforge/registries/NeoForgeRegistryCallbacks$BlockCallbacks"})
public class BlockCallbacksMixin {
    @Redirect(method = "onBake", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/block/state/StateDefinition;getPossibleStates()Lcom/google/common/collect/ImmutableList;"))
    private ImmutableList<BlockState> dynamicfix$skipEagerCacheInit(StateDefinition<Block, BlockState> definition) {
        return ImmutableList.of();
    }

    @Inject(method = "onBake", at = @At("TAIL"), remap = false)
    private void dynamicfix$invalidateCaches(Registry<Block> registry, CallbackInfo callback) {
        BlockStateCacheHandler.invalidateCache();
    }
}
