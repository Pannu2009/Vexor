package com.arzh.vexor.dynamicfix.util;

import com.mojang.datafixers.util.Either;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/**
 * Reads the payload of a datafixer {@link Either} directly, skipping the
 * allocation the public accessors would otherwise cause on hot paths.
 */
public class EitherUtil {
    private static final Class<?> LEFT_TYPE;
    private static final Class<?> RIGHT_TYPE;
    private static final MethodHandle LEFT_VALUE;
    private static final MethodHandle RIGHT_VALUE;

    static {
        try {
            LEFT_TYPE = Class.forName("com.mojang.datafixers.util.Either$Left");
            RIGHT_TYPE = Class.forName("com.mojang.datafixers.util.Either$Right");
            LEFT_VALUE = valueGetter(LEFT_TYPE);
            RIGHT_VALUE = valueGetter(RIGHT_TYPE);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Failed to hook DFU Either", failure);
        }
    }

    private static MethodHandle valueGetter(Class<?> eitherSide) throws ReflectiveOperationException {
        Field value = eitherSide.getDeclaredField("value");
        value.setAccessible(true);
        return MethodHandles.publicLookup().unreflectGetter(value)
                .asType(MethodType.methodType(Object.class, Either.class));
    }

    @SuppressWarnings("unchecked")
    public static <L, R> L leftOrNull(Either<L, R> either) {
        return either.getClass() == LEFT_TYPE ? (L) readValue(LEFT_VALUE, either) : null;
    }

    @SuppressWarnings("unchecked")
    public static <L, R> R rightOrNull(Either<L, R> either) {
        return either.getClass() == RIGHT_TYPE ? (R) readValue(RIGHT_VALUE, either) : null;
    }

    private static Object readValue(MethodHandle getter, Either<?, ?> either) {
        try {
            return getter.invokeExact(either);
        } catch (Throwable failure) {
            throw new RuntimeException(failure);
        }
    }
}
