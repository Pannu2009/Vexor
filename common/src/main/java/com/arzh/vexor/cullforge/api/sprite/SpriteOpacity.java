package com.arzh.vexor.cullforge.api.sprite;

import com.arzh.vexor.cullforge.api.data.QuadBounds;
import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public interface SpriteOpacity {
    NativeImage cullforge$getUnmipmappedImage();

    default boolean cullforge$hasTransparency() {
        return true;
    }

    default boolean cullforge$hasTransparency(QuadBounds bounds) {
        return true;
    }

    default boolean cullforge$hasTranslucency() {
        return true;
    }

    default boolean cullforge$hasTranslucency(QuadBounds bounds) {
        return true;
    }

    default boolean cullforge$hasTranslucency(@Nullable List<NativeImage> quadNatives) {
        return true;
    }

    default boolean cullforge$hasTranslucency(QuadBounds bounds, @Nullable List<NativeImage> quadNatives) {
        return true;
    }
}
