package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_bit_storage;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Arrays;

/**
 * A container read from the network sometimes arrives with a wide bit
 * storage even though every entry is palette index 0 (a uniform section).
 * Such a container is rebuilt at the minimum width, keeping the single
 * palette value it held.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerMixin<T> {

    @Shadow
    private volatile PalettedContainer.Data<T> data;

    @Shadow
    protected abstract PalettedContainer.Data<T> createOrReuseData(
            @Nullable PalettedContainer.Data<T> data, int id);

    @Inject(
            method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/level/chunk/PalettedContainer;data:Lnet/minecraft/world/level/chunk/PalettedContainer$Data;",
                    opcode = Opcodes.PUTFIELD,
                    shift = At.Shift.AFTER),
            locals = LocalCapture.CAPTURE_FAILHARD)
    private void dynamicfix$shrinkUniformStorage(FriendlyByteBuf buffer, CallbackInfo ci, int bits) {
        if (bits <= 1) {
            return;
        }
        long[] raw = this.data.storage().getRaw();
        if (raw.length == 0 || Arrays.stream(raw).anyMatch(word -> word != 0L)) {
            return;
        }
        T soleValue;
        try {
            soleValue = this.data.palette().valueFor(0);
        } catch (RuntimeException brokenPalette) {
            // Leave malformed palettes from other mods/servers untouched;
            // failing here would only mask the real problem downstream.
            return;
        }
        this.data = this.createOrReuseData(null, 0);
        this.data.palette().idFor(soleValue);
    }
}
