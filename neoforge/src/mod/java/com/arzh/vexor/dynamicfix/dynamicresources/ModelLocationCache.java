package com.arzh.vexor.dynamicfix.dynamicresources;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.ExecutionException;

/** Bounded caches from block states and items to their model locations. */
public class ModelLocationCache {

    private static final int MAX_ENTRIES = 10_000;

    private static final LoadingCache<BlockState, ModelResourceLocation> BLOCK_LOCATIONS =
            CacheBuilder.newBuilder()
                    .maximumSize(MAX_ENTRIES)
                    .build(new CacheLoader<>() {
                        @Override
                        public ModelResourceLocation load(BlockState state) {
                            return BlockModelShaper.stateToModelLocation(state);
                        }
                    });

    private static final LoadingCache<Item, ModelResourceLocation> ITEM_LOCATIONS =
            CacheBuilder.newBuilder()
                    .maximumSize(MAX_ENTRIES)
                    .build(new CacheLoader<>() {
                        @Override
                        public ModelResourceLocation load(Item item) {
                            return new ModelResourceLocation(BuiltInRegistries.ITEM.getKey(item), "inventory");
                        }
                    });

    public static ModelResourceLocation get(BlockState state) {
        return state == null ? null : loadUnchecked(BLOCK_LOCATIONS, state);
    }

    public static ModelResourceLocation get(Item item) {
        return item == null ? null : loadUnchecked(ITEM_LOCATIONS, item);
    }

    private static <K> ModelResourceLocation loadUnchecked(
            LoadingCache<K, ModelResourceLocation> cache, K key) {
        try {
            return cache.get(key);
        } catch (ExecutionException failure) {
            throw new RuntimeException(failure.getCause());
        }
    }
}
