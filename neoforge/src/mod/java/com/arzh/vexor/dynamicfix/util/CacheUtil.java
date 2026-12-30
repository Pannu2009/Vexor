package com.arzh.vexor.dynamicfix.util;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;

import java.util.function.Function;

/** Small factory helpers for Guava loading caches. */
public class CacheUtil {

    /** A size-bounded loading cache backed by a plain function. */
    public static <K, V> LoadingCache<K, V> simpleCacheForLambda(Function<K, V> function, long maxSize) {
        return CacheBuilder.newBuilder()
                .maximumSize(maxSize)
                .build(CacheLoader.from(function::apply));
    }
}
