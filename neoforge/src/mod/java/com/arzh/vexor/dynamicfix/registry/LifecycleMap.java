package com.arzh.vexor.dynamicfix.registry;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.resources.ResourceKey;

/**
 * Registration-info map where the built-in lifecycle is the implicit
 * default: reads of absent keys report it, and storing it explicitly is a
 * no-op that simply reports whatever was there before (or null), so the
 * common case never allocates an entry.
 */
public class LifecycleMap<T> extends Reference2ReferenceOpenHashMap<ResourceKey<T>, RegistrationInfo> {
    public LifecycleMap() {
        defaultReturnValue(RegistrationInfo.BUILT_IN);
    }

    @Override
    public RegistrationInfo put(ResourceKey<T> key, RegistrationInfo lifecycle) {
        if (lifecycle != defRetValue) {
            return super.put(key, lifecycle);
        }
        // Bypass the default return value to report the true previous entry.
        return super.containsKey(key) ? super.get(key) : null;
    }
}
