package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.api.quad.QuadOpacity;
import com.arzh.vexor.cullforge.api.sprite.SpriteOpacity;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BakedQuad.class)
public class BakedQuad_cacheMixin implements QuadOpacity {

    @Shadow
    @Final
    protected TextureAtlasSprite sprite;

    @Unique
    private Boolean cullforge$cachedTranslucency;

    @Override
    public boolean cullforge$getTextureTranslucency() {
        Boolean cached = this.cullforge$cachedTranslucency;
        if (cached == null) {
            cached = ((SpriteOpacity) this.sprite).cullforge$hasTranslucency();
            this.cullforge$cachedTranslucency = cached;
        }
        return cached;
    }

    @Override
    public void cullforge$resetTranslucencyCache() {
        this.cullforge$cachedTranslucency = null;
    }
}
