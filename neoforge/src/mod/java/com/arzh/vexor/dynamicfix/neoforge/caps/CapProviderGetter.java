package com.arzh.vexor.dynamicfix.neoforge.caps;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.neoforged.neoforge.capabilities.BaseCapability;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.capabilities.ICapabilityProvider;
import net.neoforged.neoforge.capabilities.ItemCapability;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reaches the private provider maps of NeoForge capabilities so identical
 * provider lists can be shared instead of duplicated per target.
 */
public class CapProviderGetter {

    private static final MethodHandle BLOCK_PROVIDERS;
    private static final MethodHandle ITEM_PROVIDERS;
    private static final MethodHandle ENTITY_PROVIDERS;
    private static final boolean ACCESS_AVAILABLE;

    private static final Map<?, List<ICapabilityProvider<?, ?, ?>>> NO_PROVIDERS = new HashMap<>();

    static {
        MethodHandle block = null;
        MethodHandle item = null;
        MethodHandle entity = null;
        boolean available;
        try {
            block = providerGetterFor(BlockCapability.class);
            item = providerGetterFor(ItemCapability.class);
            entity = providerGetterFor(EntityCapability.class);
            available = true;
        } catch (ReflectiveOperationException failure) {
            failure.printStackTrace();
            block = null;
            item = null;
            entity = null;
            available = false;
        }
        BLOCK_PROVIDERS = block;
        ITEM_PROVIDERS = item;
        ENTITY_PROVIDERS = entity;
        ACCESS_AVAILABLE = available;
    }

    private static MethodHandle providerGetterFor(Class<? extends BaseCapability> capabilityClass)
            throws ReflectiveOperationException {
        var providersField = capabilityClass.getDeclaredField("providers");
        providersField.setAccessible(true);
        return MethodHandles.publicLookup().unreflectGetter(providersField);
    }

    @SuppressWarnings("unchecked")
    public static <T extends BaseCapability> Map<?, List<ICapabilityProvider<?, ?, ?>>> getProviderMap(T cap) {
        if (!ACCESS_AVAILABLE) {
            return NO_PROVIDERS;
        }
        try {
            if (cap instanceof BlockCapability<?, ?> blockCap) {
                return (Map<?, List<ICapabilityProvider<?, ?, ?>>>) BLOCK_PROVIDERS.invokeExact(blockCap);
            }
            if (cap instanceof ItemCapability<?, ?> itemCap) {
                return (Map<?, List<ICapabilityProvider<?, ?, ?>>>) ITEM_PROVIDERS.invokeExact(itemCap);
            }
            if (cap instanceof EntityCapability<?, ?> entityCap) {
                return (Map<?, List<ICapabilityProvider<?, ?, ?>>>) ENTITY_PROVIDERS.invokeExact(entityCap);
            }
            return NO_PROVIDERS;
        } catch (Throwable failure) {
            throw new RuntimeException("Couldn't get map", failure);
        }
    }

    /**
     * Replaces every provider list with one shared immutable copy per distinct
     * list content. List equality is defined by contents, so equal lists from
     * different targets collapse onto the same instance.
     */
    public static void deduplicateCap(BaseCapability<?, ?> cap) {
        Map<?, List<ICapabilityProvider<?, ?, ?>>> providersByTarget = getProviderMap(cap);
        if (providersByTarget.isEmpty()) {
            return;
        }
        ObjectOpenHashSet<List<ICapabilityProvider<?, ?, ?>>> sharedLists = new ObjectOpenHashSet<>();
        for (Map.Entry<?, List<ICapabilityProvider<?, ?, ?>>> entry : providersByTarget.entrySet()) {
            List<ICapabilityProvider<?, ?, ?>> current = entry.getValue();
            List<ICapabilityProvider<?, ?, ?>> shared = sharedLists.get(current);
            if (shared == null) {
                shared = List.copyOf(current);
                sharedLists.add(shared);
            }
            entry.setValue(shared);
        }
    }
}
