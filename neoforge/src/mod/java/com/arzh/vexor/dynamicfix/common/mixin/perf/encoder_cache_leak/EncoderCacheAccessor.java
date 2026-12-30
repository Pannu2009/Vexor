package com.arzh.vexor.dynamicfix.common.mixin.perf.encoder_cache_leak;

import com.google.common.cache.LoadingCache;
import net.minecraft.util.EncoderCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the encoder cache so its entries can be dropped on reload. */
@Mixin(EncoderCache.class)
public interface EncoderCacheAccessor {
    @Accessor("cache")
    LoadingCache<?, ?> dynamicfix$getCache();
}
