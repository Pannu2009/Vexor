package com.arzh.vexor.dynamicfix.common.mixin.perf.ticking_chunk_alloc;

import net.minecraft.world.entity.ambient.Bat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.time.LocalDate;


/** The calendar date is re-read at most every 30 seconds instead of per bat tick. */
@Mixin(value = Bat.class, priority = 1200)
public class BatMixin {
    @Unique
    private static final long DYNAMICFIX_DATE_TTL_MS = 30_000L;

    @Unique
    private static LocalDate dynamicfix$cachedDate;

    @Unique
    private static long dynamicfix$cachedAtMs = -1L;

    @Redirect(method = "isHalloween", require = 0, at = @At(value = "INVOKE",
            target = "Ljava/time/LocalDate;now()Ljava/time/LocalDate;"))
    private static LocalDate dynamicfix$currentDate() {
        long nowMs = System.currentTimeMillis();
        if (dynamicfix$cachedDate == null
                || Math.abs(nowMs - dynamicfix$cachedAtMs) > DYNAMICFIX_DATE_TTL_MS) {
            dynamicfix$cachedDate = LocalDate.now();
            dynamicfix$cachedAtMs = System.currentTimeMillis();
        }
        return dynamicfix$cachedDate;
    }
}
