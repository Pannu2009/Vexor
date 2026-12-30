package com.arzh.vexor.dynamicfix.common.mixin.perf.model_optimizations;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Multipart selectors rebuild the same state predicate for every block that
 * shares a state definition; caching per definition removes that repeat work.
 */
@Mixin(Selector.class)
@ClientOnlyMixin
public class SelectorMixin {
    @Unique
    private final ConcurrentHashMap<StateDefinition<Block, BlockState>, Predicate<BlockState>>
            dynamicfix$predicates = new ConcurrentHashMap<>();

    @Inject(method = "getPredicate", at = @At("HEAD"), cancellable = true)
    private void dynamicfix$serveCached(StateDefinition<Block, BlockState> definition,
                                        CallbackInfoReturnable<Predicate<BlockState>> cir) {
        Predicate<BlockState> cached = dynamicfix$predicates.get(definition);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(method = "getPredicate", at = @At("RETURN"))
    private void dynamicfix$rememberBuilt(StateDefinition<Block, BlockState> definition,
                                          CallbackInfoReturnable<Predicate<BlockState>> cir) {
        dynamicfix$predicates.put(definition, cir.getReturnValue());
    }
}
