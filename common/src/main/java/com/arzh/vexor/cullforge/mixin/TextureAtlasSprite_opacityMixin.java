package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.api.data.QuadBounds;
import com.arzh.vexor.cullforge.api.sprite.SpriteOpacity;
import com.arzh.vexor.cullforge.mixin.accessors.SpriteContentsAccessor;
import com.arzh.vexor.cullforge.utils.SpriteUtils;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(TextureAtlasSprite.class)
public class TextureAtlasSprite_opacityMixin implements SpriteOpacity {

    @Shadow
    @Final
    private SpriteContents contents;

    @Override
    public NativeImage cullforge$getUnmipmappedImage() {
        return ((SpriteContentsAccessor) this.contents).getImage();
    }

    @Override
    public boolean cullforge$hasTransparency() {
        return SpriteUtils.doesHaveTransparency(this.cullforge$getUnmipmappedImage());
    }

    @Override
    public boolean cullforge$hasTransparency(QuadBounds bounds) {
        // Bounds do not narrow the transparency probe.
        return this.cullforge$hasTransparency();
    }

    @Override
    public boolean cullforge$hasTranslucency() {
        return this.cullforge$hasTranslucency((List<NativeImage>) null);
    }

    @Override
    public boolean cullforge$hasTranslucency(QuadBounds bounds) {
        return this.cullforge$hasTranslucency(bounds, null);
    }

    @Override
    public boolean cullforge$hasTranslucency(@Nullable List<NativeImage> quadNatives) {
        return SpriteUtils.doesHaveTranslucency(this.cullforge$getUnmipmappedImage(), quadNatives);
    }

    @Override
    public boolean cullforge$hasTranslucency(QuadBounds bounds, @Nullable List<NativeImage> quadNatives) {
        return SpriteUtils.doesHaveTranslucency(this.cullforge$getUnmipmappedImage(), bounds, quadNatives);
    }
}
