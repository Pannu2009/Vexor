package com.arzh.vexor.dynamicfix.util;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;

public final class RegistryListUtil {
    private RegistryListUtil() {
    }

    /**
     * Grows a list to the requested size. For array-backed lists the backing
     * array is first sized to a power of two so repeated growth during
     * registration does not keep reallocating; new slots read as null, as
     * with {@code list.size(int)}.
     */
    public static void setSizeSmart(ObjectList<?> list, int size) {
        if (!(list instanceof ObjectArrayList) || size <= list.size()) {
            list.size(size);
            return;
        }
        int highestBit = Integer.highestOneBit(size);
        int capacity = highestBit == size ? size : highestBit << 1;
        ((ObjectArrayList<?>) list).ensureCapacity(capacity);
        while (list.size() < size) {
            list.add(null);
        }
    }
}
