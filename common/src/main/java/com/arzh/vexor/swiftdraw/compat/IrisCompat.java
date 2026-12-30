package com.arzh.vexor.swiftdraw.compat;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;

import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

/**
 * Reflective bridge into Iris' immediate-mode state. Iris extends the
 * vertex format while rendering the level; batched GUI draws must opt
 * out of that extension, which these handles control.
 */
public final class IrisCompat {

    public static boolean IRIS_LOADED = false;

    public static BooleanSupplier isRenderingLevel;
    public static BooleanConsumer renderWithExtendedVertexFormat;
    public static ThreadLocal<Boolean> skipExtension;

    private IrisCompat() {
    }

    public static void init() {
        try {
            Class<?> state = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
            Field renderingLevel = accessibleField(state, "isRenderingLevel");
            isRenderingLevel = () -> readBoolean(renderingLevel);
            Field extendedFormat = accessibleField(state, "renderWithExtendedVertexFormat");
            renderWithExtendedVertexFormat = value -> writeBoolean(extendedFormat, value);
            Field skip = accessibleField(state, "skipExtension");
            @SuppressWarnings("unchecked")
            ThreadLocal<Boolean> skipExtensionHandle = (ThreadLocal<Boolean>) skip.get(null);
            skipExtension = skipExtensionHandle;
            IRIS_LOADED = true;
        } catch (Throwable t) {
            IRIS_LOADED = false;
            SwiftDraw.LOGGER.error("Failed to initialize Iris compatibility; "
                + "Iris bridge disabled. Try updating Iris and vexor.", t);
        }
    }

    private static Field accessibleField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static boolean readBoolean(Field field) {
        try {
            return field.getBoolean(null);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private static void writeBoolean(Field field, boolean value) {
        try {
            field.setBoolean(null, value);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }
}
