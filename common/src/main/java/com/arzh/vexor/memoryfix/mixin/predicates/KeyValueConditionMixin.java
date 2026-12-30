package com.arzh.vexor.memoryfix.mixin.predicates;

import com.arzh.vexor.memoryfix.impl.KeyValueConditionImpl;
import com.google.common.base.Splitter;
import net.minecraft.client.renderer.block.model.multipart.KeyValueCondition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Predicate;

@Mixin(value = KeyValueCondition.class, priority = 2000)
public class KeyValueConditionMixin {
    @Shadow
    @Final
    private String key;

    @Shadow
    @Final
    private String value;

    @Shadow
    @Final
    private static Splitter PIPE_SPLITTER;

    /**
     * @author MemoryFix
     * @reason Share leaf predicates per property/value pair.
     */
    @Overwrite
    public Predicate<BlockState> getPredicate(StateDefinition<Block, BlockState> stateContainer) {
        return KeyValueConditionImpl.getPredicate(stateContainer, key, value, PIPE_SPLITTER);
    }
}
