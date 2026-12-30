package com.arzh.vexor.dynamicfix.common.mixin.perf.faster_texture_stitching;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.arzh.vexor.dynamicfix.textures.StbStitcher;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.StitcherException;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Packs large atlases with the native rectangle packer instead of the vanilla loop. */
@Mixin(Stitcher.class)
@ClientOnlyMixin
public class StitcherMixin<T extends Stitcher.Entry> {
    @Shadow
    @Final
    private List<Stitcher.Holder<T>> texturesToBeStitched;

    @Shadow
    private int storageX;

    @Shadow
    private int storageY;

    @Shadow
    @Final
    private int maxWidth;

    @Shadow
    @Final
    private int maxHeight;

    @Shadow
    @Final
    private static Comparator<Stitcher.Holder<?>> HOLDER_COMPARATOR;

    @Unique
    private List<StbStitcher.LoadableSpriteInfo<T>> dynamicfix$packedSprites;

    @Inject(method = "stitch", at = @At("HEAD"), cancellable = true)
    private void dynamicfix$packWithNativePacker(CallbackInfo ci) {
        this.dynamicfix$packedSprites = null;
        if (!DynamicFixPlatformHooks.INSTANCE.isLoadingNormally()) {
            DynamicFix.LOGGER.error("Using vanilla stitcher implementation due to invalid loading state");
            return;
        }
        if (this.texturesToBeStitched.size() < 100) {
            // Small atlases stay on the vanilla path, which also keeps exact
            // texture alignments other mods may rely on.
            return;
        }
        ci.cancel();

        ObjectArrayList<Stitcher.Holder<T>> ordered = new ObjectArrayList<>(this.texturesToBeStitched);
        ordered.sort(HOLDER_COMPARATOR);
        @SuppressWarnings("unchecked")
        Stitcher.Holder<T>[] holders = ordered.toArray(new Stitcher.Holder[0]);

        Pair<Pair<Integer, Integer>, List<StbStitcher.LoadableSpriteInfo<T>>> packed =
                StbStitcher.packRects(holders);
        this.storageX = packed.getFirst().getFirst();
        this.storageY = packed.getFirst().getSecond();

        if (this.storageX > this.maxWidth || this.storageY > this.maxHeight) {
            DynamicFix.LOGGER.error("Requested atlas size {}x{} exceeds maximum of {}x{}",
                    this.storageX, this.storageY, this.maxWidth, this.maxHeight);
            throw new StitcherException(holders[0].entry(),
                    Stream.of(holders).map(Stitcher.Holder::entry).collect(ImmutableList.toImmutableList()));
        }
        this.dynamicfix$packedSprites = packed.getSecond();
    }

    @Inject(method = "gatherSprites", at = @At("HEAD"), cancellable = true)
    private void dynamicfix$emitPackedSprites(Stitcher.SpriteLoader<T> loader, CallbackInfo ci) {
        List<StbStitcher.LoadableSpriteInfo<T>> packed = this.dynamicfix$packedSprites;
        if (packed == null) {
            return;
        }
        ci.cancel();
        packed.forEach(info -> loader.load(info.info, info.x, info.y));
    }
}
