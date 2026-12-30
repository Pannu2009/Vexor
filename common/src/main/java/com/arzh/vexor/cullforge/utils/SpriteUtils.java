package com.arzh.vexor.cullforge.utils;

import com.arzh.vexor.cullforge.api.data.QuadBounds;
import com.arzh.vexor.cullforge.api.sprite.SpriteOpacity;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class SpriteUtils {
    private record Region(int minX, int maxX, int minY, int maxY) {
        static Region whole(int width, int height) {
            return new Region(0, width, 0, height);
        }

        static Region clamped(@Nullable QuadBounds bounds, int width, int height) {
            if (bounds == null) {
                return whole(width, height);
            }
            return new Region(Math.max(0, bounds.getMinX()), Math.min(bounds.getMaxX(), width),
                    Math.max(0, bounds.getMinY()), Math.min(bounds.getMaxY(), height));
        }
    }

    public static boolean doesHaveTransparency(TextureAtlasSprite sprite) {
        return spriteHasTransparency(sprite, Region.whole(sprite.contents().width(), sprite.contents().height()));
    }

    public static boolean doesHaveTransparency(TextureAtlasSprite sprite, QuadBounds bounds) {
        return spriteHasTransparency(sprite,
                Region.clamped(bounds, sprite.contents().width(), sprite.contents().height()));
    }

    private static boolean spriteHasTransparency(TextureAtlasSprite sprite, Region region) {
        for (int frame : sprite.contents().getUniqueFrames().toArray()) {
            for (int y = region.minY(); y < region.maxY(); y++) {
                for (int x = region.minX(); x < region.maxX(); x++) {
                    if (sprite.contents().isTransparent(frame, x, y)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean doesHaveTransparency(NativeImage nativeImage) {
        return imageHasTransparency(nativeImage, Region.whole(nativeImage.getWidth(), nativeImage.getHeight()));
    }

    public static boolean doesHaveTransparency(NativeImage nativeImage, QuadBounds bounds) {
        return imageHasTransparency(nativeImage,
                Region.clamped(bounds, nativeImage.getWidth(), nativeImage.getHeight()));
    }

    private static boolean imageHasTransparency(NativeImage image, Region region) {
        if (!image.format().hasAlpha()) {
            return false;
        }
        for (int y = region.minY(); y < region.maxY(); y++) {
            for (int x = region.minX(); x < region.maxX(); x++) {
                if (image.getLuminanceOrAlpha(x, y) == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean doesHaveTranslucency(NativeImage image, @Nullable List<NativeImage> orMatch) {
        return scanTranslucency(image, orMatch, Region.whole(image.getWidth(), image.getHeight()));
    }

    public static boolean doesHaveTranslucency(NativeImage image, QuadBounds bounds,
                                               @Nullable List<NativeImage> orMatch) {
        return scanTranslucency(image, orMatch,
                Region.clamped(bounds, image.getWidth(), image.getHeight()));
    }

    private static boolean scanTranslucency(NativeImage image, @Nullable List<NativeImage> orMatch, Region region) {
        if (!image.format().hasAlpha()) {
            return false;
        }
        for (int y = region.minY(); y < region.maxY(); y++) {
            for (int x = region.minX(); x < region.maxX(); x++) {
                if (image.getLuminanceOrAlpha(x, y) == -1) {
                    continue;
                }
                if (orMatch == null || !matchedByOpaquePixel(orMatch, x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchedByOpaquePixel(List<NativeImage> candidates, int x, int y) {
        for (NativeImage candidate : candidates) {
            if (x <= candidate.getWidth() && y <= candidate.getHeight()
                    && candidate.getLuminanceOrAlpha(x, y) == -1) {
                return true;
            }
        }
        return false;
    }

    public static void printOpacity(TextureAtlasSprite sprite) {
        printOpacity(sprite, null);
    }

    public static void printOpacity(TextureAtlasSprite sprite, @Nullable QuadBounds bounds) {
        NativeImage image = ((SpriteOpacity) sprite).cullforge$getUnmipmappedImage();
        if (image.format().hasLuminanceOrAlpha()) {
            printOpacity(image, bounds);
        }
    }

    public static void printOpacity(NativeImage nativeImage, @Nullable QuadBounds bounds) {
        if (!nativeImage.format().hasLuminanceOrAlpha()) {
            return;
        }
        Region region = Region.clamped(bounds, nativeImage.getWidth(), nativeImage.getHeight());
        for (int y = region.minY(); y < region.maxY(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = region.minX(); x < region.maxX(); x++) {
                row.append(String.format("%4d", nativeImage.getLuminanceOrAlpha(x, y)));
                if (x != region.maxX() - 1) {
                    row.append(',');
                }
            }
            System.out.println(row);
        }
    }
}
