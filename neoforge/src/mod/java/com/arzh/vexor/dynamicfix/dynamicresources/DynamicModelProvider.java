package com.arzh.vexor.dynamicfix.dynamicresources;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Short-lived soft cache in front of on-demand model loading. Entries expire
 * three minutes after last access and the cache holds at most a thousand.
 */
public class DynamicModelProvider {
    private final Map<ResourceLocation, UnbakedModel> internalModels;
    private final Cache<ResourceLocation, Optional<UnbakedModel>> cache = CacheBuilder.newBuilder()
            .concurrencyLevel(8)
            .maximumSize(1000)
            .expireAfterAccess(3, TimeUnit.MINUTES)
            .softValues()
            .build();

    public DynamicModelProvider(Map<ResourceLocation, UnbakedModel> initialModels) {
        this.internalModels = initialModels;
    }

    public UnbakedModel getModel(ResourceLocation location) {
        try {
            return cache.get(location, () -> Optional.ofNullable(loadModel(location)))
                    .orElse(null);
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure.getCause());
        }
    }

    private UnbakedModel loadModel(ResourceLocation location) {
        return null; // loading not implemented yet; every lookup misses
    }
}
