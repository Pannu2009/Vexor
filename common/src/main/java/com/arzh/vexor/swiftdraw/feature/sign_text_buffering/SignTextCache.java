package com.arzh.vexor.swiftdraw.feature.sign_text_buffering;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.RemovalCause;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.block.entity.SignText;

import java.util.concurrent.TimeUnit;

/**
 * Maps sign text to its slot in the sign atlas. Entries expire five
 * seconds after last access; expiry frees the atlas slot (explicit
 * invalidation does not, because {@link #clearCache()} clears the whole
 * atlas right after).
 */
public class SignTextCache implements ResourceManagerReloadListener {

    public final SignAtlasFramebuffer signAtlasFramebuffer = new SignAtlasFramebuffer();

    public final Cache<SignText, SignAtlasFramebuffer.Slot> slotCache = CacheBuilder.newBuilder()
        .expireAfterAccess(5, TimeUnit.SECONDS)
        .removalListener(notification -> {
            if (notification.getCause() == RemovalCause.EXPLICIT) {
                return;
            }
            SignAtlasFramebuffer.Slot slot = (SignAtlasFramebuffer.Slot) notification.getValue();
            if (slot != null) {
                slot.markFree();
            }
        })
        .build();

    public final RenderType renderLayer = RenderType.text(signAtlasFramebuffer.getTextureId());

    public void clearCache() {
        slotCache.invalidateAll();
        signAtlasFramebuffer.clear();
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        clearCache();
    }
}
