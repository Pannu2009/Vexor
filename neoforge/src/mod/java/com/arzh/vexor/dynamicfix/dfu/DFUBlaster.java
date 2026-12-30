package com.arzh.vexor.dynamicfix.dfu;

import com.arzh.vexor.dynamicfix.DynamicFix;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/**
 * DataFixerUpper keeps unbounded static caches that are only useful while
 * old data is being upgraded. A daemon thread empties them once a minute of
 * quiet has passed; {@link #kick()} postpones the clearing while upgrades
 * are still happening.
 */
public class DFUBlaster {
    // CACHE_FIELDS and the timing constants must be declared before
    // CACHES_TO_CLEAR: static initializers run in declaration order, and
    // locateCaches() reads CACHE_FIELDS. Declaring CACHES_TO_CLEAR first
    // left CACHE_FIELDS null during <clinit> (26.22 pre-bootstrap NPE).
    private static final String[][] CACHE_FIELDS = {
            {"com.mojang.datafixers.DSL$Instances", "TAGGED_CHOICE_TYPE_CACHE"},
            {"com.mojang.datafixers.functions.Fold", "HMAP_APPLY_CACHE"},
            {"com.mojang.datafixers.types.Type", "REWRITE_CACHE"},
    };

    private static final long QUIET_PERIOD_NANOS = TimeUnit.SECONDS.toNanos(60);

    private static final AtomicLong CLEAR_AT_NANOS =
            new AtomicLong(System.nanoTime() + QUIET_PERIOD_NANOS);

    /** Reflective handles to the DFU caches, resolved once at class load. */
    private static final List<Map<?, ?>> CACHES_TO_CLEAR = locateCaches();

    private static List<Map<?, ?>> locateCaches() {
        List<Map<?, ?>> found = new ArrayList<>(CACHE_FIELDS.length);
        for (String[] target : CACHE_FIELDS) {
            collectCache(found, target[0], target[1]);
        }
        return found;
    }

    private static void collectCache(List<Map<?, ?>> sink, String className, String fieldName) {
        try {
            Field field = Class.forName(className).getDeclaredField(fieldName);
            field.setAccessible(true);
            if (Map.class.isAssignableFrom(field.getType())) {
                Map<?, ?> map = (Map<?, ?>) field.get(null);
                if (map != null) sink.add(map);
            } else {
                DynamicFix.LOGGER.error("Field {} on class {} is not a map", field, className);
            }
        } catch (ReflectiveOperationException failure) {
            DynamicFix.LOGGER.error("Error tracking DFU field {} on class {}",
                    fieldName, className, failure);
        }
    }

    /** Starts the clearing thread. Each call starts another one. */
    public static void blastMaps() {
        new CleanerThread().start();
    }

    /** Pushes the next clearing a full quiet period into the future. */
    public static void kick() {
        CLEAR_AT_NANOS.set(System.nanoTime() + QUIET_PERIOD_NANOS);
    }

    static class CleanerThread extends Thread {
        CleanerThread() {
            setName("DFU cleaning thread");
            setPriority(1);
            setDaemon(true);
        }

        @Override
        public void run() {
            while (true) {
                long deadline = CLEAR_AT_NANOS.get();
                long remaining = deadline - System.nanoTime();
                if (remaining > 0) {
                    LockSupport.parkNanos(remaining);
                }
                // Re-read after parking: a kick during the wait moves the
                // deadline, and only an unmoved, reached deadline clears.
                long currentDeadline = CLEAR_AT_NANOS.get();
                if (System.nanoTime() >= currentDeadline) {
                    CACHES_TO_CLEAR.forEach(map -> { if (map != null) map.clear(); });
                    CLEAR_AT_NANOS.compareAndSet(
                            currentDeadline, System.nanoTime() + QUIET_PERIOD_NANOS);
                }
            }
        }
    }
}
