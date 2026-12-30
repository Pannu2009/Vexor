package com.arzh.vexor.leakseal.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small helper for reaching private members of game and loader classes
 * through method handles. Private lookups are cached per class; a failed
 * lookup is logged and reported as null so callers decide how to fail.
 */
public final class HandleAccess {

    private static final Logger LOGGER = LogManager.getLogger("Vexor-LeakSeal");
    private static final MethodHandles.Lookup SELF = MethodHandles.lookup();
    private static final Map<Class<?>, MethodHandles.Lookup> LOOKUPS = new ConcurrentHashMap<>();

    private HandleAccess() {
    }

    /** Handle for a field, or a hard failure if it cannot be resolved. */
    public static VarHandle field(Class<?> owner, String name, Class<?> type, boolean isStatic) {
        VarHandle handle = tryField(owner, name, type, isStatic);
        if (handle == null) {
            throw new IllegalStateException("No field handle for " + owner.getName() + "#" + name);
        }
        return handle;
    }

    /** Handle for a method, or a hard failure if it cannot be resolved. */
    public static MethodHandle method(Class<?> owner, String name, MethodType type, boolean isStatic) {
        MethodHandle handle = tryMethod(owner, name, type, isStatic);
        if (handle == null) {
            throw new IllegalStateException("No method handle for " + owner.getName() + "#" + name);
        }
        return handle;
    }

    /** The canonical constructor of a record class. */
    public static Constructor<?> recordConstructor(Class<?> recordClass) {
        Class<?>[] componentTypes = Arrays.stream(recordClass.getRecordComponents())
                .map(RecordComponent::getType)
                .toArray(Class<?>[]::new);
        for (Constructor<?> ctor : recordClass.getDeclaredConstructors()) {
            if (Arrays.equals(ctor.getParameterTypes(), componentTypes)) {
                return ctor;
            }
        }
        throw new IllegalStateException("No canonical constructor on record " + recordClass.getName());
    }

    /** A nested class of {@code parent} looked up by its binary name. */
    public static Class<?> nestedClass(Class<?> parent, String binaryName) {
        for (Class<?> member : parent.getNestMembers()) {
            if (member.getName().equals(binaryName)) {
                return member;
            }
        }
        throw new IllegalStateException("No nested class " + binaryName + " inside " + parent.getName());
    }

    /** Reads a static field through its handle. */
    public static Object readStatic(VarHandle handle) {
        return handle.get();
    }

    /** Loads a class by name, failing hard if it does not exist. */
    public static Class<?> classByName(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("Class not found: " + name, missing);
        }
    }

    @Nullable
    private static MethodHandles.Lookup lookupIn(Class<?> owner) {
        MethodHandles.Lookup cached = LOOKUPS.get(owner);
        if (cached != null) {
            return cached;
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(owner, SELF);
            LOOKUPS.put(owner, lookup);
            return lookup;
        } catch (IllegalAccessException denied) {
            LOGGER.warn("Private lookup denied for {}", owner.getName());
            return null;
        }
    }

    @Nullable
    private static VarHandle tryField(Class<?> owner, String name, Class<?> type, boolean isStatic) {
        MethodHandles.Lookup lookup = lookupIn(owner);
        if (lookup == null) {
            return null;
        }
        try {
            return isStatic
                    ? lookup.findStaticVarHandle(owner, name, type)
                    : lookup.findVarHandle(owner, name, type);
        } catch (ReflectiveOperationException missing) {
            LOGGER.warn("Field {}#{} of type {} not reachable", owner.getName(), name, type.getName());
            return null;
        }
    }

    @Nullable
    private static MethodHandle tryMethod(Class<?> owner, String name, MethodType type, boolean isStatic) {
        MethodHandles.Lookup lookup = lookupIn(owner);
        if (lookup == null) {
            return null;
        }
        try {
            return isStatic
                    ? lookup.findStatic(owner, name, type)
                    : lookup.findVirtual(owner, name, type);
        } catch (ReflectiveOperationException missing) {
            LOGGER.warn("Method {}#{} {} not reachable", owner.getName(), name, type);
            return null;
        }
    }
}
