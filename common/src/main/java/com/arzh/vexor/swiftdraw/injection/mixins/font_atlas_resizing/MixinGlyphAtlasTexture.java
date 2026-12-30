package com.arzh.vexor.swiftdraw.injection.mixins.font_atlas_resizing;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import net.minecraft.client.gui.font.FontTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla glyph atlases are 256px and fill up fast, forcing extra
 * textures and draw calls. Grow them to 2048px when the feature is on.
 * The decision is snapshotted per texture at construction time.
 */
@Mixin(FontTexture.class)
public abstract class MixinGlyphAtlasTexture {

    @Unique
    private boolean swiftdraw$growAtlas;

    @Inject(method = "<init>", at = @At(value = "CTOR_HEAD", unsafe = true))
    private void swiftdraw$snapshotSetting(CallbackInfo ci) {
        this.swiftdraw$growAtlas = SwiftDraw.runtimeConfig.font_atlas_resizing;
    }

    @ModifyConstant(method = "*", constant = @Constant(intValue = 256))
    private int swiftdraw$atlasSize(int vanilla) {
        return this.swiftdraw$growAtlas ? 2048 : vanilla;
    }

    @ModifyConstant(method = "*", constant = @Constant(floatValue = 256F))
    private float swiftdraw$atlasSizeF(float vanilla) {
        return this.swiftdraw$growAtlas ? 2048F : vanilla;
    }
}
