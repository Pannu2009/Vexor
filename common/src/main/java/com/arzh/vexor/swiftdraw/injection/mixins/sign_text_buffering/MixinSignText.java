package com.arzh.vexor.swiftdraw.injection.mixins.sign_text_buffering;

import com.arzh.vexor.swiftdraw.injection.interfaces.SignTextAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.SignText;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;
import java.util.Objects;

/**
 * Sign text doubles as a cache key for its baked atlas slot, so it needs
 * value equality, a stable cached hash, and a flag for text that must
 * never be baked (obfuscated text animates every frame).
 */
@Mixin(SignText.class)
public abstract class MixinSignText implements SignTextAccess {

    @Shadow
    @Final
    private Component[] messages;

    @Shadow
    @Final
    private Component[] filteredMessages;

    @Shadow
    @Final
    private DyeColor color;

    @Shadow
    @Final
    private boolean hasGlowingText;

    @Shadow
    @Nullable
    private FormattedCharSequence[] renderMessages;

    @Unique
    private boolean swiftdraw$cacheable;

    @Unique
    private boolean swiftdraw$cacheableDecided;

    @Unique
    private int swiftdraw$hash;

    @Unique
    private boolean swiftdraw$hashReady;

    @Inject(method = "getRenderMessages", at = @At("RETURN"))
    private void swiftdraw$decideCacheable(CallbackInfoReturnable<FormattedCharSequence[]> cir) {
        if (this.swiftdraw$cacheableDecided) {
            return;
        }
        this.swiftdraw$cacheableDecided = true;
        this.swiftdraw$cacheable = true;
        for (FormattedCharSequence line : this.renderMessages) {
            line.accept((index, style, codePoint) -> {
                if (style.isObfuscated()) {
                    this.swiftdraw$cacheable = false;
                    return false;
                }
                return true;
            });
            if (!this.swiftdraw$cacheable) {
                break;
            }
        }
    }

    @Inject(method = "getRenderMessages", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/block/entity/SignText;renderMessages:[Lnet/minecraft/util/FormattedCharSequence;", opcode = Opcodes.PUTFIELD))
    private void swiftdraw$forgetDecision(CallbackInfoReturnable<FormattedCharSequence[]> cir) {
        this.swiftdraw$cacheable = false;
        this.swiftdraw$cacheableDecided = false;
        this.swiftdraw$hash = 0;
        this.swiftdraw$hashReady = false;
    }

    @Override
    public boolean swiftdraw$shouldCache() {
        return this.swiftdraw$cacheable;
    }

    @Override
    public void swiftdraw$setShouldCache(boolean shouldCache) {
        this.swiftdraw$cacheable = shouldCache;
    }

    @Override
    public boolean equals(Object other) {
        if (other == this) {
            return true;
        }
        if (other == null || other.getClass() != this.getClass()) {
            return false;
        }
        MixinSignText that = (MixinSignText) other;
        return this.hasGlowingText == that.hasGlowingText
            && this.color == that.color
            && Arrays.equals(this.messages, that.messages)
            && Arrays.equals(this.filteredMessages, that.filteredMessages);
    }

    @Override
    public int hashCode() {
        if (!this.swiftdraw$hashReady) {
            this.swiftdraw$hashReady = true;
            int result = Objects.hash(this.color, this.hasGlowingText);
            result = 31 * result + Arrays.hashCode(this.messages);
            result = 31 * result + Arrays.hashCode(this.filteredMessages);
            this.swiftdraw$hash = result;
        }
        return this.swiftdraw$hash;
    }
}
