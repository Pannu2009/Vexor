package com.arzh.vexor.cullforge.mixin;

import com.arzh.vexor.cullforge.api.map.MapOpacity;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MapItemSavedData.class)
public class MapItemSavedData_cacheMixin implements MapOpacity {

    @Unique
    private boolean cullforge$transparentPixelSeen;

    @Override
    public boolean cullforge$hasTransparency() {
        return this.cullforge$transparentPixelSeen;
    }

    @Inject(method = "setColor", at = @At("HEAD"))
    private void cullforge$watchPaintedPixel(int x, int z, byte color, CallbackInfo ci) {
        this.cullforge$transparentPixelSeen |= color == 0;
    }

    @Inject(
            method = "load",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;colors:[B",
                    opcode = 181,
                    shift = At.Shift.AFTER
            )
    )
    private static void cullforge$scanLoadedPixels(CompoundTag tag, HolderLookup.Provider provider,
                                                   CallbackInfoReturnable<MapItemSavedData> cir,
                                                   @Local MapItemSavedData map) {
        for (byte pixel : map.colors) {
            if (pixel == 0) {
                ((MapItemSavedData_cacheMixin) (Object) map).cullforge$transparentPixelSeen = true;
                break;
            }
        }
    }
}
