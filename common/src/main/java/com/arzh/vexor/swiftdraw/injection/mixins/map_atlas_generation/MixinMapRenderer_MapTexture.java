package com.arzh.vexor.swiftdraw.injection.mixins.map_atlas_generation;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.feature.map_atlas_generation.MapAtlasTexture;
import com.arzh.vexor.swiftdraw.injection.interfaces.MapRenderAccess;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.MapRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static com.arzh.vexor.swiftdraw.feature.map_atlas_generation.MapAtlasTexture.ATLAS_SIZE;
import static com.arzh.vexor.swiftdraw.feature.map_atlas_generation.MapAtlasTexture.MAP_SIZE;

/**
 * A map instance backed by an atlas slot instead of its own texture.
 * The vanilla texture field is filled with a shared dummy that is never
 * registered, uploaded, or closed; all real work goes to the atlas.
 * Priority 1100 keeps the local variable table intact for other mods.
 */
@Mixin(value = MapRenderer.MapInstance.class, priority = 1100)
public abstract class MixinMapRenderer_MapTexture {

    @Shadow
    private MapItemSavedData data;

    @Mutable
    @Shadow
    @Final
    private DynamicTexture texture;

    @Shadow
    @Final
    MapRenderer this$0;

    @Unique
    private static final DynamicTexture swiftdraw$dummy = swiftdraw$makeDummy();

    @Unique
    private MapAtlasTexture swiftdraw$atlas;

    @Unique
    private int swiftdraw$slotX;

    @Unique
    private int swiftdraw$slotY;

    /** A DynamicTexture shell with no GL texture behind it. */
    @Unique
    private static DynamicTexture swiftdraw$makeDummy() {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
            return (DynamicTexture) allocate.invoke(theUnsafe.get(null), DynamicTexture.class);
        } catch (Throwable t) {
            throw new RuntimeException("Failed to allocate dummy map texture", t);
        }
    }

    @Unique
    private MapRenderAccess swiftdraw$renderer() {
        return (MapRenderAccess) this.this$0;
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(IIZ)Lnet/minecraft/client/renderer/texture/DynamicTexture;"))
    private DynamicTexture swiftdraw$textureForSlot(int width, int height, boolean useMipmaps, @Local int id) {
        int packed = this.swiftdraw$renderer().swiftdraw$getAtlasMapping(id);
        if (packed == -1) {
            // No slot was assigned: stay on the vanilla per-map texture.
            SwiftDraw.LOGGER.warn("Map " + id + " is not in an atlas");
            return new DynamicTexture(width, height, useMipmaps);
        }
        this.swiftdraw$slotX = ((packed >> 8) & 0xFF) * MAP_SIZE;
        this.swiftdraw$slotY = (packed & 0xFF) * MAP_SIZE;
        this.swiftdraw$atlas = this.swiftdraw$renderer().swiftdraw$getMapAtlasTexture(packed >> 16);
        if (this.swiftdraw$atlas == null) {
            throw new IllegalStateException("getMapAtlasTexture returned null for packedLocation " + packed + " (map " + id + ")");
        }
        return swiftdraw$dummy;
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;register(Ljava/lang/String;Lnet/minecraft/client/renderer/texture/DynamicTexture;)Lnet/minecraft/resources/ResourceLocation;"))
    private ResourceLocation swiftdraw$registerSlot(TextureManager manager, String id, DynamicTexture texture) {
        if (this.swiftdraw$atlas == null) {
            return manager.register(id, texture);
        }
        this.texture = null;
        return this.swiftdraw$atlas.getIdentifier();
    }

    @Inject(method = "updateTexture", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$uploadSlot(CallbackInfo ci) {
        if (this.swiftdraw$atlas == null) {
            return;
        }
        ci.cancel();
        DynamicTexture atlasTexture = this.swiftdraw$atlas.getTexture();
        NativeImage image = atlasTexture.getPixels();
        if (image == null) {
            throw new IllegalStateException("Atlas texture has already been closed");
        }
        byte[] colours = this.data.colors;
        for (int y = 0; y < MAP_SIZE; y++) {
            int rowStart = y * MAP_SIZE;
            for (int x = 0; x < MAP_SIZE; x++) {
                image.setPixelRGBA(this.swiftdraw$slotX + x, this.swiftdraw$slotY + y,
                    MapColor.getColorFromPackedId(colours[rowStart + x]));
            }
        }
        atlasTexture.bind();
        image.upload(0, this.swiftdraw$slotX, this.swiftdraw$slotY,
            this.swiftdraw$slotX, this.swiftdraw$slotY, MAP_SIZE, MAP_SIZE, false, false);
    }

    @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setUv(FF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"), slice = @Slice(from = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;addVertex(Lorg/joml/Matrix4f;FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;", ordinal = 0), to = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setLight(I)Lcom/mojang/blaze3d/vertex/VertexConsumer;", ordinal = 3)))
    private VertexConsumer swiftdraw$slotUv(VertexConsumer consumer, float u, float v) {
        if (this.swiftdraw$atlas != null && (u == 0F || u == 1F) && (v == 0F || v == 1F)) {
            u = (this.swiftdraw$slotX + u * MAP_SIZE) / ATLAS_SIZE;
            v = (this.swiftdraw$slotY + v * MAP_SIZE) / ATLAS_SIZE;
        }
        return consumer.setUv(u, v);
    }

    @Inject(method = "close", at = @At("HEAD"), cancellable = true)
    private void swiftdraw$keepDummyOpen(CallbackInfo ci) {
        if (this.swiftdraw$atlas != null) {
            ci.cancel();
        }
    }
}
