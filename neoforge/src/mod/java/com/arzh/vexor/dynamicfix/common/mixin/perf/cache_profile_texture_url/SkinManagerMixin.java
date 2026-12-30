package com.arzh.vexor.dynamicfix.common.mixin.perf.cache_profile_texture_url;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Caches profile-texture hashes for a minute. Resolving a hash walks the
 * texture URL every time, and the same textures are looked up repeatedly
 * while skins load and register.
 */
@Mixin(targets = {"net/minecraft/client/resources/SkinManager$TextureCache"})
@ClientOnlyMixin
public class SkinManagerMixin {

    @Unique
    private final Cache<MinecraftProfileTexture, String> vexor$hashCache = CacheBuilder.newBuilder()
            .expireAfterAccess(60, TimeUnit.SECONDS)
            .concurrencyLevel(1)
            .build();

    @Redirect(method = {"getOrLoad", "registerTexture"},
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;getHash()Ljava/lang/String;",
                    remap = false))
    private String vexor$cachedHash(MinecraftProfileTexture texture) {
        String known = this.vexor$hashCache.getIfPresent(texture);
        if (known != null) {
            return known;
        }
        try {
            return this.vexor$hashCache.get(texture, texture::getHash);
        } catch (ExecutionException e) {
            throw new RuntimeException("Failed to resolve profile texture hash", e);
        }
    }
}
