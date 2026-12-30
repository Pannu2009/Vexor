package com.arzh.vexor.dynamicfix.dynamicresources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.mojang.blaze3d.audio.SoundBuffer;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Sound buffers are kept only while they might still be playing: an entry
 * expires once it has been untouched for its own playback duration plus a
 * grace period, at which point its OpenAL buffer is discarded. Entries are
 * held least-recently-used first, so expiry only ever scans from the front
 * until it meets a live entry.
 */
public class DynamicSoundHelpers {
    private static final long EVICTION_GRACE_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final boolean TRACE = Boolean.getBoolean("vexor.fixes.debugDynamicSoundLoading");

    /** Implemented on the sound buffer itself by a mixin. */
    public interface SoundBufAccess {
        long dynamicfix$getDurationNanos();
    }

    public static final class Cache extends AbstractMap<ResourceLocation, CompletableFuture<SoundBuffer>> {
        private final Object2ObjectLinkedOpenHashMap<ResourceLocation, Slot> slots =
                new Object2ObjectLinkedOpenHashMap<>();

        public Cache(Map<ResourceLocation, CompletableFuture<SoundBuffer>> initial) {
            putAll(initial);
        }

        @Override
        public CompletableFuture<SoundBuffer> get(Object key) {
            if (!(key instanceof ResourceLocation location)) {
                return null;
            }
            Slot slot = slots.getAndMoveToLast(location);
            CompletableFuture<SoundBuffer> result = slot == null ? null : slot.touchAndGet();
            evictExpired();
            return result;
        }

        @Override
        public CompletableFuture<SoundBuffer> put(ResourceLocation key,
                                                  CompletableFuture<SoundBuffer> value) {
            if (TRACE) {
                DynamicFix.LOGGER.info("Loaded sound {}", key);
            }
            Slot replaced = slots.putAndMoveToLast(key, new Slot(value));
            return replaced == null ? null : replaced.touchAndGet();
        }

        private void evictExpired() {
            long now = System.nanoTime();
            var iterator = slots.object2ObjectEntrySet().fastIterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                Slot slot = entry.getValue();
                if (!slot.expiredAt(now)) {
                    break;
                }
                if (TRACE) {
                    DynamicFix.LOGGER.warn("Evicted sound {} with duration {} ms",
                            entry.getKey(), slot.durationNanos() / 1_000_000);
                }
                slot.discard();
                iterator.remove();
            }
        }

        @Override
        public @NotNull Set<Map.Entry<ResourceLocation, CompletableFuture<SoundBuffer>>> entrySet() {
            return new AbstractSet<>() {
                @Override
                public Iterator<Map.Entry<ResourceLocation, CompletableFuture<SoundBuffer>>> iterator() {
                    Iterator<Map.Entry<ResourceLocation, Slot>> backing = slots.entrySet().iterator();
                    return new Iterator<>() {
                        @Override
                        public boolean hasNext() {
                            return backing.hasNext();
                        }

                        @Override
                        public Map.Entry<ResourceLocation, CompletableFuture<SoundBuffer>> next() {
                            Map.Entry<ResourceLocation, Slot> entry = backing.next();
                            return new AbstractMap.SimpleImmutableEntry<>(
                                    entry.getKey(), entry.getValue().buffer);
                        }
                    };
                }

                @Override
                public int size() {
                    return slots.size();
                }

                @Override
                public void clear() {
                    slots.clear();
                }
            };
        }

        private static final class Slot {
            private final CompletableFuture<SoundBuffer> buffer;
            private long lastTouchedNanos = System.nanoTime();

            Slot(CompletableFuture<SoundBuffer> buffer) {
                this.buffer = buffer;
            }

            CompletableFuture<SoundBuffer> touchAndGet() {
                lastTouchedNanos = System.nanoTime();
                return buffer;
            }

            long durationNanos() {
                SoundBuffer loaded = buffer.getNow(null);
                return loaded == null ? 0 : ((SoundBufAccess) loaded).dynamicfix$getDurationNanos();
            }

            boolean expiredAt(long now) {
                long duration = durationNanos();
                return duration > 0 && now - lastTouchedNanos >= duration + EVICTION_GRACE_NANOS;
            }

            void discard() {
                buffer.thenAccept(SoundBuffer::discardAlBuffer);
            }
        }
    }
}
