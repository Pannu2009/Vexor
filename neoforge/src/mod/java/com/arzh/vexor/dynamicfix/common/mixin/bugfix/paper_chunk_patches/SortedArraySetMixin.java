package com.arzh.vexor.dynamicfix.common.mixin.bugfix.paper_chunk_patches;

import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import java.util.AbstractSet;
import java.util.function.Predicate;
import net.minecraft.util.SortedArraySet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SortedArraySet.class)
@RequiresMod("!moonrise")
public abstract class SortedArraySetMixin<T> extends AbstractSet<T> {
    @Shadow
    private T[] contents;

    @Shadow
    private int size;

    /**
     * Removes matching entries by compacting the backing array in place.
     * The scan first locates a removable entry so that a no-op call leaves
     * the array untouched; survivors are then shifted down over the gaps.
     */
    @Override
    public boolean removeIf(Predicate<? super T> filter) {
        T[] entries = this.contents;
        int count = this.size;

        int firstRemoved = 0;
        while (firstRemoved < count && !filter.test(entries[firstRemoved])) {
            firstRemoved++;
        }
        if (firstRemoved == count) {
            return false;
        }

        int writeIndex = firstRemoved;
        for (int readIndex = firstRemoved; readIndex < count; readIndex++) {
            T entry = entries[readIndex];
            if (!filter.test(entry)) {
                entries[writeIndex++] = entry;
            }
        }
        for (int i = writeIndex; i < count; i++) {
            entries[i] = null;
        }
        this.size = writeIndex;
        return true;
    }
}
