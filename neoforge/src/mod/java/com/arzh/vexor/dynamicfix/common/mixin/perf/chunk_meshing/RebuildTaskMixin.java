package com.arzh.vexor.dynamicfix.common.mixin.perf.chunk_meshing;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import com.arzh.vexor.dynamicfix.util.blockpos.SectionBlockPosIterator;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Section compilation always walks one 16x16x16 section, so the generic
 * between-closed iterator (with its per-step bounds bookkeeping) can be
 * swapped for a dedicated section iterator anchored at the first corner.
 */
@Mixin(value = SectionCompiler.class, priority = 2000)
@ClientOnlyMixin
@RequiresMod("!fluidlogged")
public class RebuildTaskMixin {

    @Redirect(
            method = "compile",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/BlockPos;betweenClosed(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Ljava/lang/Iterable;"),
            require = 0)
    private Iterable<BlockPos> dynamicfix$sectionPositions(BlockPos firstPos, BlockPos secondPos) {
        return () -> new SectionBlockPosIterator(firstPos);
    }
}
