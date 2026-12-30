package com.arzh.vexor.dynamicfix.common.mixin.perf.forge_registry_alloc;

import java.util.AbstractList;
import java.util.stream.Collector;
import java.util.stream.Stream;
import net.minecraft.world.level.levelgen.DebugLevelSource;
import net.neoforged.neoforge.registries.GameData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The debug world's valid-state list is just the block state id map in order,
 * so expose it as a view over that map instead of collecting a copy.
 */
@Mixin(DebugLevelSource.class)
public class DebugLevelSourceMixin {
    @Redirect(method = "initValidStates",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/stream/Stream;collect(Ljava/util/stream/Collector;)Ljava/lang/Object;",
                    ordinal = 0),
            remap = false)
    private static Object dynamicfix$statesAsIdView(Stream<?> stream, Collector<?, ?, ?> collector) {
        var statesById = GameData.getBlockStateIDMap();
        return new AbstractList<>() {
            @Override
            public int size() {
                return statesById.size();
            }

            @Override
            public Object get(int index) {
                Object state = statesById.byId(index);
                if (state == null) {
                    throw new IndexOutOfBoundsException();
                }
                return state;
            }
        };
    }
}
