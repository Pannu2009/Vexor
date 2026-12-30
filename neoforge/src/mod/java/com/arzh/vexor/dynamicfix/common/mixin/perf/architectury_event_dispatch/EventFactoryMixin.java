package com.arzh.vexor.dynamicfix.common.mixin.perf.architectury_event_dispatch;

import com.arzh.vexor.dynamicfix.annotation.RequiresMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dispatches Architectury event listeners through cached method handles
 * instead of reflective invocation on every event. Each listener method is
 * unreflected once, adapted to take the argument array as a spreader, and
 * then reused for the lifetime of the process.
 */
@Pseudo
@Mixin(targets = {"dev/architectury/event/EventFactory"}, remap = false)
@RequiresMod("architectury")
public class EventFactoryMixin {

    @Unique
    private static final MethodType VEXOR$DISPATCH_TYPE =
            MethodType.methodType(Object.class, Object.class, Object[].class);

    @Unique
    private static final Map<Method, MethodHandle> VEXOR$DISPATCHERS = new ConcurrentHashMap<>();

    /**
     * @author Vexor DynamicFix
     * @reason reflective dispatch per event is needlessly slow; a cached
     *         method handle per listener method does the same call faster
     */
    @Overwrite
    private static Object invokeMethod(Object listener, Method method, Object[] args) throws Throwable {
        MethodHandle dispatcher = VEXOR$DISPATCHERS.computeIfAbsent(method, EventFactoryMixin::vexor$buildDispatcher);
        return dispatcher.invokeExact(listener, args);
    }

    @Unique
    private static MethodHandle vexor$buildDispatcher(Method method) {
        try {
            // Fixed arity: a varargs listener receives its trailing array as
            // one element of args, so it must not be re-collected.
            return MethodHandles.lookup()
                    .unreflect(method)
                    .asFixedArity()
                    .asSpreader(Object[].class, method.getParameterCount())
                    .asType(VEXOR$DISPATCH_TYPE);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot dispatch event listener " + method, e);
        }
    }
}
