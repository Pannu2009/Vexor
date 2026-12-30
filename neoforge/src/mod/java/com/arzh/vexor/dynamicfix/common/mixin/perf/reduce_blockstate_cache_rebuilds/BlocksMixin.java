package com.arzh.vexor.dynamicfix.common.mixin.perf.reduce_blockstate_cache_rebuilds;

import com.arzh.vexor.dynamicfix.blockstate.BlockStateCacheHandler;
import com.arzh.vexor.dynamicfix.duck.IBlockState;
import java.util.function.Consumer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Block state caches rebuild lazily on first use, so the eager rebuild during
 * bootstrap and registry rebuilds is replaced with a simple invalidation.
 */
@Mixin(value = Blocks.class, priority = 1100)
public class BlocksMixin {
    @ModifyArg(method = "rebuildCache",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/core/IdMapper;forEach(Ljava/util/function/Consumer;)V"),
            index = 0)
    private static Consumer dynamicfix$invalidateInsteadOfRebuilding(Consumer original) {
        BlockStateCacheHandler.invalidateCache();
        return ignored -> {
        };
    }

    // require = 0: NeoForge removes this cache initialisation from Blocks.
    @Redirect(method = "<clinit>",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;initCache()V"),
            require = 0)
    private static void dynamicfix$deferCacheInit(BlockState state) {
        Items.AIR.asItem(); // keep Items classloading side effects other mods may rely on
        ((IBlockState) state).clearCache();
    }
}
