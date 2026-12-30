package com.arzh.vexor.dynamicfix.dynamiclanguages;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.ForwardingMap;
import com.google.common.collect.Maps;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.resources.Resource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Language entries that stay on disk until asked for. Each key points either
 * at its already-known text or at the pack file that defines it; files are
 * parsed on first use and held through soft references. Materializing folds
 * everything into a plain immutable map.
 */
public class DynamicLanguageMap extends ForwardingMap<String, String> {

    /** Key to text, or to the {@link Resource} supplying the text; null once materialized. */
    private volatile Map<String, Object> pendingEntries;

    private final LoadingCache<Resource, Map<String, String>> parsedFiles = CacheBuilder.newBuilder()
            .softValues()
            .build(new CacheLoader<>() {
                @Override
                public Map<String, String> load(Resource resource) {
                    return readLanguageFile(resource);
                }
            });

    private volatile Map<String, String> visibleEntries;

    private DynamicLanguageMap(Map<String, Object> pendingEntries) {
        this.pendingEntries = pendingEntries;
        this.visibleEntries = Maps.asMap(pendingEntries.keySet(), this::resolve);
    }

    /**
     * Builds the lazy view over vanilla language data: a key whose final text
     * matches what a file provides is replaced by a pointer to that file, so
     * the string itself need not stay in memory.
     */
    public static Map<String, String> forVanillaData(Map<String, String> rawLanguageContents,
                                                     List<Resource> languageResources) {
        Map<String, Object> pending = new HashMap<>(rawLanguageContents);
        for (Resource resource : languageResources) {
            try (var stream = resource.open()) {
                Language.loadFromJson(stream, (key, value) -> {
                    if (value != null && value.equals(pending.get(key))) {
                        pending.put(key, resource);
                    }
                });
            } catch (Exception ignored) {
                // An unreadable file simply leaves its entries as plain text.
            }
        }
        return new DynamicLanguageMap(Map.copyOf(pending));
    }

    private static Map<String, String> readLanguageFile(Resource resource) {
        Map<String, String> entries = new Object2ObjectOpenHashMap<>();
        // A pack closed by a resource reload throws IllegalStateException, not IOException.
        try (var stream = resource.open()) {
            Language.loadFromJson(stream, entries::put);
        } catch (Exception failure) {
            DynamicFix.LOGGER.error("Error loading language data from {}", resource.sourcePackId(), failure);
        }
        return entries;
    }

    private String resolve(String key) {
        Map<String, Object> pending = this.pendingEntries;
        if (pending == null) {
            return this.visibleEntries.get(key);
        }
        Object held = pending.get(key);
        return held instanceof Resource resource
                ? this.parsedFiles.getUnchecked(resource).get(key)
                : (String) held;
    }

    @Override
    protected Map<String, String> delegate() {
        return this.visibleEntries;
    }

    @Override
    public String getOrDefault(Object key, String defaultValue) {
        String value = delegate().get(key);
        return value == null ? defaultValue : value;
    }

    /** Loads every outstanding file once and swaps in a plain immutable map. */
    public void materialize() {
        Map<String, Object> pending = this.pendingEntries;
        if (pending == null) {
            return;
        }
        Map<String, String> resolved = Maps.newHashMapWithExpectedSize(pending.size());
        Map<Resource, List<String>> keysPerFile = new IdentityHashMap<>();
        pending.forEach((key, held) -> {
            if (held instanceof Resource resource) {
                keysPerFile.computeIfAbsent(resource, unused -> new ArrayList<>()).add(key);
            } else {
                resolved.put(key, (String) held);
            }
        });
        // File by file, so only one parsed file sits next to the result.
        keysPerFile.forEach((resource, keys) -> {
            Map<String, String> fileEntries = this.parsedFiles.getIfPresent(resource);
            if (fileEntries == null) {
                fileEntries = readLanguageFile(resource);
            } else {
                this.parsedFiles.invalidate(resource);
            }
            for (String key : keys) {
                String value = fileEntries.get(key);
                if (value != null) {
                    resolved.put(key, value);
                }
            }
        });
        this.visibleEntries = Map.copyOf(resolved);
        this.pendingEntries = null;
        this.parsedFiles.invalidateAll();
    }
}
