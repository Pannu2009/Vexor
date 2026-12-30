package com.arzh.vexor.dynamicfix.common.mixin.feature.cause_lag_by_disabling_threads;

import com.arzh.vexor.dynamicfix.util.SingleThreadedWorkerService;
import net.minecraft.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

import java.util.concurrent.ExecutorService;

/**
 * Diagnostic feature: funnels all of {@link Util}'s background work through a
 * single worker so the cost of losing background parallelism can be measured.
 */
@Mixin(Util.class)
public class UtilMixin {
    @Shadow
    @Final
    @Mutable
    private static final ExecutorService BACKGROUND_EXECUTOR = new SingleThreadedWorkerService();
}
