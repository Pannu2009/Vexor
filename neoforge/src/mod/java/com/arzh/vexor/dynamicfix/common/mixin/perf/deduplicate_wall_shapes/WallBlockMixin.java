package com.arzh.vexor.dynamicfix.common.mixin.perf.deduplicate_wall_shapes;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wall blocks built from the same six shape measurements produce identical
 * shapes, so the first vanilla wall's result is shared with later ones whose
 * property set matches exactly.
 */
@Mixin(WallBlock.class)
public abstract class WallBlockMixin extends Block {
    @Unique
    private static final Map<List<Float>, CachedShapes> DYNAMICFIX_SHAPES = new HashMap<>();

    @Unique
    private record CachedShapes(Map<Map<Property<?>, Comparable<?>>, VoxelShape> byValues,
                                StateDefinition<Block, BlockState> definition) {
    }

    public WallBlockMixin(Properties properties) {
        super(properties);
    }

    @Unique
    private static List<Float> dynamicfix$key(float a, float b, float c, float d, float e, float f) {
        return ImmutableList.of(a, b, c, d, e, f);
    }

    @Inject(method = "makeShapes", at = @At("HEAD"), cancellable = true)
    private synchronized void dynamicfix$reuseShapes(float a, float b, float c, float d, float e, float f,
                                                     CallbackInfoReturnable<Map<BlockState, VoxelShape>> callback) {
        CachedShapes cached = DYNAMICFIX_SHAPES.get(dynamicfix$key(a, b, c, d, e, f));
        if (cached == null
                || !cached.definition().getProperties().equals(this.stateDefinition.getProperties())) {
            return;
        }
        ImmutableMap.Builder<BlockState, VoxelShape> rebuilt = ImmutableMap.builder();
        for (BlockState state : this.stateDefinition.getPossibleStates()) {
            VoxelShape shape = cached.byValues().get(state.getValues());
            if (shape == null) {
                return; // incomplete entry: let vanilla compute it
            }
            rebuilt.put(state, shape);
        }
        callback.setReturnValue(rebuilt.build());
    }

    @Inject(method = "makeShapes", at = @At("RETURN"))
    private synchronized void dynamicfix$rememberShapes(float a, float b, float c, float d, float e, float f,
                                                        CallbackInfoReturnable<Map<BlockState, VoxelShape>> callback) {
        if ((Class<?>) this.getClass() != WallBlock.class) {
            return; // only plain vanilla walls may seed the shared cache
        }
        DYNAMICFIX_SHAPES.computeIfAbsent(dynamicfix$key(a, b, c, d, e, f), key -> {
            Map<Map<Property<?>, Comparable<?>>, VoxelShape> byValues = new HashMap<>();
            callback.getReturnValue().forEach((state, shape) -> byValues.put(state.getValues(), shape));
            return new CachedShapes(byValues, this.stateDefinition);
        });
    }
}
