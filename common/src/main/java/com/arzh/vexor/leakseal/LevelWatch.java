package com.arzh.vexor.leakseal;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
 */
public interface LevelWatch {

    void leakseal$levelChanged(@Nullable ClientLevel level);

    static void watch(LevelWatch watcher) {
        Registry.add(watcher);
    }

    /** Weak registry of watchers; dead entries are pruned on each dispatch. */
    final class Registry {

        private static final List<WeakReference<LevelWatch>> WATCHERS = new ArrayList<>();

        private Registry() {
        }

        static void add(LevelWatch watcher) {
            synchronized (WATCHERS) {
                WATCHERS.add(new WeakReference<>(watcher));
            }
        }

        static void dispatch(@Nullable ClientLevel level) {
            synchronized (WATCHERS) {
                Iterator<WeakReference<LevelWatch>> it = WATCHERS.iterator();
                while (it.hasNext()) {
                    LevelWatch watcher = it.next().get();
                    if (watcher == null) {
                        it.remove();
                    } else {
                        watcher.leakseal$levelChanged(level);
                    }
                }
                ((ArrayList<?>) WATCHERS).trimToSize();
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
