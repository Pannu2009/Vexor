package com.arzh.vexor.dynamicfix.common.mixin.bugfix.cofh_core_crash;

import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;

/**
 * CoFH's flag registry is read and populated from several threads without
 * locking, which can corrupt its hash map. Every internal call that creates
 * a flag is funnelled through a block synchronised on that map.
 */
@Pseudo
@Mixin(targets = {"cofh/lib/util/flags/FlagManager"}, remap = false)
@RequiresMod("cofh_core")
public class FlagManagerMixin {
    @Shadow
    @Final
    private static Object2ObjectOpenHashMap<String, ?> FLAGS;

    // Resolved reflectively so the mixin does not bind to the supplier type
    // the target happens to return.
    @Unique
    private static final MethodHandle dynamicfix$createFlag = dynamicfix$resolveCreateFlag();

    @Unique
    private static MethodHandle dynamicfix$resolveCreateFlag() {
        try {
            Method method = MethodHandles.lookup().lookupClass()
                    .getDeclaredMethod("getOrCreateFlag", String.class);
            method.setAccessible(true);
            return MethodHandles.lookup().unreflect(method);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "getOrCreateFlag"), require = 0)
    @Coerce
    private Object dynamicfix$createFlagLocked(@Coerce Object owner, String flag) {
        if (owner != this) {
            throw new AssertionError("Redirect targeted bad getOrCreateFlag invocation");
        }
        synchronized (FLAGS) {
            try {
                return dynamicfix$createFlag.invoke((Object) this, flag);
            } catch (RuntimeException failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new RuntimeException(failure);
            }
        }
    }
}
