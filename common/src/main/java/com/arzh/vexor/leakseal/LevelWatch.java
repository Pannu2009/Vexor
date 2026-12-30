package com.arzh.vexor.leakseal;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Objects that hold on to the client level register here so they can drop or
 * refresh that reference when the level in the render engines changes,
 * instead of keeping an unloaded level alive. Watchers are held weakly, so
 * registering never extends an object's lifetime.
 *
 * <p>Dead-memory hygiene: registration is de-duplicated by identity (the
 * same watcher registering on every level load keeps exactly one entry and
 * one callback per swap), every registration and removal sweeps entries
 * whose watcher has already been collected, and {@link #unwatch} lets an
 * owner release its entry immediately on unload instead of leaving a dead
 * weak reference behind until the next swap. The registry therefore holds
 * at most one small entry per live watcher, never an ever-growing tail of
 * dead ones. Dispatch snapshots the live watchers and calls them outside
 * the registry lock, isolating a throwing watcher so it cannot block the
 * others from releasing the old level.
 */
public interface LevelWatch {

    void leakseal$levelChanged(@Nullable ClientLevel level);

    static void watch(LevelWatch watcher) {
        if (watcher != null) {
            Registry.add(watcher);
        }
    }

    /** Drop {@code watcher}'s entry now (owner unload/dispose path). */
    static void unwatch(LevelWatch watcher) {
        if (watcher != null) {
            Registry.remove(watcher);
        }
    }

    /** Weak registry of watchers; dead entries are swept on every
     *  registration, removal, and dispatch. */
    final class Registry {

        private static final Logger LOGGER =
                LogManager.getLogger("Vexor-LeakSeal");

        /** Shrink the backing array once this many dead entries were
         *  swept in one pass, so capacity does not pin dead memory
         *  after a burst of short-lived watchers. */
        private static final int TRIM_AFTER_SWEEP = 32;

        private static final List<WeakReference<LevelWatch>> WATCHERS =
                new ArrayList<>();

        /** Largest size seen since the last trim; the backing array's
         *  capacity tracks this, so it is the dead-memory watermark. */
        private static int peakSize;

        private Registry() {
        }

        static void add(LevelWatch watcher) {
            synchronized (WATCHERS) {
                int swept = 0;
                boolean present = false;
                Iterator<WeakReference<LevelWatch>> it = WATCHERS.iterator();
                while (it.hasNext()) {
                    LevelWatch current = it.next().get();
                    if (current == null) {
                        it.remove();
                        swept++;
                    } else if (current == watcher) {
                        present = true;
                    }
                }
                if (!present) {
                    WATCHERS.add(new WeakReference<>(watcher));
                }
                maybeTrim(swept);
            }
        }

        static void remove(LevelWatch watcher) {
            synchronized (WATCHERS) {
                int swept = 0;
                Iterator<WeakReference<LevelWatch>> it = WATCHERS.iterator();
                while (it.hasNext()) {
                    LevelWatch current = it.next().get();
                    if (current == null || current == watcher) {
                        it.remove();
                        swept++;
                    }
                }
                maybeTrim(swept);
            }
        }

        static void dispatch(@Nullable ClientLevel level) {
            List<LevelWatch> live = new ArrayList<>();
            synchronized (WATCHERS) {
                int swept = 0;
                Iterator<WeakReference<LevelWatch>> it = WATCHERS.iterator();
                while (it.hasNext()) {
                    LevelWatch watcher = it.next().get();
                    if (watcher == null) {
                        it.remove();
                        swept++;
                    } else {
                        live.add(watcher);
                    }
                }
                maybeTrim(swept);
            }
            // Callbacks run outside the lock: a watcher may register or
            // unregister itself from inside its callback, and one
            // throwing watcher must not stop the rest from releasing
            // the old level (fail-open per watcher).
            for (LevelWatch watcher : live) {
                try {
                    watcher.leakseal$levelChanged(level);
                } catch (RuntimeException failure) {
                    LOGGER.warn("Level watcher failed to release the old "
                            + "level, isolated: {}", failure.toString());
                }
            }
        }

        /** Current entry count (live plus not-yet-swept dead). */
        static int size() {
            synchronized (WATCHERS) {
                return WATCHERS.size();
            }
        }

        private static void maybeTrim(int swept) {
            int size = WATCHERS.size();
            peakSize = Math.max(peakSize, size);
            // Trim after a big sweep, or once the live set has shrunk
            // to a quarter of its peak, so the backing array does not
            // keep peak capacity (dead references) forever.
            if (swept >= TRIM_AFTER_SWEEP
                    || (peakSize >= TRIM_AFTER_SWEEP * 2
                            && size < peakSize / 4)) {
                ((ArrayList<?>) WATCHERS).trimToSize();
                peakSize = size;
            }
        }
    }

    /** Posted after the client swaps the level used by its render engines. */
    class LevelChanged extends Event {

        private final @Nullable ClientLevel level;

        public LevelChanged(@Nullable ClientLevel level) {
            this.level = level;
        }

        public @Nullable ClientLevel getLevel() {
            return level;
        }
    }

    @EventBusSubscriber(modid = "vexor", value = Dist.CLIENT)
    class Manager {

        @SubscribeEvent
        public static void onLevelChanged(LevelChanged event) {
            Registry.dispatch(event.getLevel());
        }
    }
}
