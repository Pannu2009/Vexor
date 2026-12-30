package com.arzh.vexor.dynamicfix.neoforge.dynresources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.util.ForwardingInclDefaultsMap;
import com.google.common.collect.ForwardingMap;
import com.google.common.collect.Sets;
import com.google.common.graph.GraphBuilder;
import com.google.common.graph.MutableGraph;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Presents the lazily-baked model registry to mods during the model bake
 * event as if every model already existed. The full set of top-level model
 * locations is computed up front from the block/item registries and the
 * item model files on disk, so key-set style access sees the complete
 * universe while values still bake on demand through the delegate.
 *
 * <p>A few mods are restricted to their own models plus their dependencies'
 * (see {@link #RESTRICTED_MODS}); for them, locations outside that set are
 * hidden and a missing own model resolves to the missing model instead of
 * null, matching what they would have seen with eager baking.
 */
public class ModelBakeEventHelper {
    private enum Visibility {
        NONE,
        SELF_AND_DEPS,
        EVERYTHING
    }

    private static final Map<String, Visibility> RESTRICTED_MODS = Map.of(
            "eternal_starlight", Visibility.SELF_AND_DEPS,
            "alexscaves", Visibility.SELF_AND_DEPS,
            "refinedstorage", Visibility.SELF_AND_DEPS,
            "cabletiers", Visibility.SELF_AND_DEPS,
            "estrogen", Visibility.SELF_AND_DEPS);

    private static final Set<String> ALREADY_WARNED = new HashSet<>();

    private final Map<ModelResourceLocation, BakedModel> registry;
    private final Set<ModelResourceLocation> allLocations;
    private final Set<String> namespacesWithModels;
    private final MutableGraph<String> dependencyGraph;

    public ModelBakeEventHelper(Map<ModelResourceLocation, BakedModel> modelRegistry) {
        this.registry = modelRegistry;
        this.allLocations = new ObjectLinkedOpenHashSet<>(
                countBlockStates() + BuiltInRegistries.ITEM.size());
        this.namespacesWithModels = new ObjectOpenHashSet<>(ModList.get().size());
        collectRegistryLocations();
        collectItemModelFiles();
        for (ModelResourceLocation location : modelRegistry.keySet()) {
            namespacesWithModels.add(location.id().getNamespace());
        }
        this.dependencyGraph = buildDependencyGraph();
    }

    private static int countBlockStates() {
        int total = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            total += block.getStateDefinition().getPossibleStates().size();
        }
        return total;
    }

    private void collectRegistryLocations() {
        ModelLocationBuilder builder = new ModelLocationBuilder();
        BuiltInRegistries.BLOCK.entrySet().forEach(entry -> {
            var id = entry.getKey().location();
            builder.generateForBlock(allLocations, entry.getValue(), id);
            namespacesWithModels.add(id.getNamespace());
        });
        BuiltInRegistries.ITEM.keySet().forEach(key -> {
            allLocations.add(new ModelResourceLocation(key, "inventory"));
            namespacesWithModels.add(key.getNamespace());
        });
        allLocations.addAll(registry.keySet());
    }

    private void collectItemModelFiles() {
        // Standard item model locations are listed even when no item uses
        // them, so mods that remap item models still detect their presence.
        FileToIdConverter lister = FileToIdConverter.json("models/item");
        lister.listMatchingResources(Minecraft.getInstance().getResourceManager())
                .keySet()
                .forEach(file -> {
                    allLocations.add(ModelResourceLocation.inventory(lister.fileToId(file)));
                    namespacesWithModels.add(file.getNamespace());
                });
    }

    private MutableGraph<String> buildDependencyGraph() {
        MutableGraph<String> graph = GraphBuilder.undirected().build();
        ModList.get().forEachModContainer((id, container) -> {
            graph.addNode(id);
            container.getModInfo().getDependencies()
                    .forEach(dependency -> graph.addNode(dependency.getModId()));
        });
        for (String id : graph.nodes()) {
            Optional<? extends ModContainer> container = ModList.get().getModContainerById(id);
            if (container.isEmpty()) {
                continue;
            }
            for (IModInfo.ModVersion dependency : container.get().getModInfo().getDependencies()) {
                String dependencyId = dependency.getModId();
                boolean linkable = !Objects.equals(id, dependencyId)
                        && !dependencyId.equals("minecraft")
                        && namespacesWithModels.contains(dependencyId);
                if (linkable) {
                    graph.putEdge(id, dependencyId);
                }
            }
        }
        return graph;
    }

    public Map<ModelResourceLocation, BakedModel> wrapRegistry(String modId) {
        Visibility visibility = RESTRICTED_MODS.getOrDefault(modId, Visibility.EVERYTHING);
        if (visibility == Visibility.NONE) {
            return warningRegistry(modId);
        }
        Set<String> visibleMods = visibleModIds(modId);
        Set<ModelResourceLocation> visibleLocations;
        if (visibility == Visibility.SELF_AND_DEPS) {
            DynamicFix.LOGGER.debug("Mod {} is restricted to seeing models from mods: [{}]",
                    modId, String.join(", ", visibleMods));
            visibleLocations = Sets.filter(allLocations,
                    location -> visibleMods.contains(location.id().getNamespace()));
        } else {
            visibleLocations = allLocations;
        }
        BakedModel missing = registry.get(ModelBakery.MISSING_MODEL_LOCATION);
        return new EmulatedModelRegistry(modId, visibleMods, missing, visibleLocations);
    }

    private Set<String> visibleModIds(String modId) {
        Set<String> neighbours;
        try {
            neighbours = dependencyGraph.adjacentNodes(modId);
        } catch (IllegalArgumentException unknownMod) {
            neighbours = Set.of();
        }
        if (neighbours.isEmpty()) {
            return Set.of(modId);
        }
        Set<String> visible = new ObjectOpenHashSet<>();
        visible.add(modId);
        visible.addAll(neighbours);
        return Set.copyOf(visible);
    }

    /**
     * Registry view for mods that must not enumerate it: bulk access still
     * works through the delegate, but warns once per mod that it will not
     * behave as expected with lazy baking.
     */
    private Map<ModelResourceLocation, BakedModel> warningRegistry(String modId) {
        return new ForwardingInclDefaultsMap<ModelResourceLocation, BakedModel>() {
            @Override
            protected Map<ModelResourceLocation, BakedModel> delegate() {
                return registry;
            }

            private void warnOnce() {
                if (ALREADY_WARNED.add(modId)) {
                    DynamicFix.LOGGER.warn("Mod '{}' is accessing Map#keySet/entrySet/values/replaceAll "
                            + "on the model registry map inside its event handler. This probably won't "
                            + "work as expected with dynamic resources on. Prefer using Map#get/put and "
                            + "constructing ModelResourceLocations another way.", modId);
                }
            }

            @Override
            public Set<ModelResourceLocation> keySet() {
                warnOnce();
                return super.keySet();
            }

            @Override
            public Set<Entry<ModelResourceLocation, BakedModel>> entrySet() {
                warnOnce();
                return super.entrySet();
            }

            @Override
            public Collection<BakedModel> values() {
                warnOnce();
                return super.values();
            }

            @Override
            public void replaceAll(BiFunction<? super ModelResourceLocation,
                    ? super BakedModel, ? extends BakedModel> function) {
                warnOnce();
                super.replaceAll(function);
            }
        };
    }

    /** The emulated full registry handed to a mod's bake-event handler. */
    public class EmulatedModelRegistry extends ForwardingMap<ModelResourceLocation, BakedModel> {
        private final String modId;
        private final Set<String> visibleMods;
        private final BakedModel missingModel;
        private final Set<ModelResourceLocation> visibleLocations;

        private EmulatedModelRegistry(String modId, Set<String> visibleMods,
                                      BakedModel missingModel,
                                      Set<ModelResourceLocation> visibleLocations) {
            this.modId = modId;
            this.visibleMods = visibleMods;
            this.missingModel = missingModel;
            this.visibleLocations = visibleLocations;
        }

        @Override
        protected Map<ModelResourceLocation, BakedModel> delegate() {
            return registry;
        }

        @Override
        public BakedModel get(@Nullable Object key) {
            BakedModel model = super.get(key);
            if (model == null && key instanceof ModelResourceLocation location
                    && visibleMods.contains(location.id().getNamespace())) {
                DynamicFix.LOGGER.warn("Model {} is missing, but was requested in model bake event. "
                        + "Returning missing model", key);
                return missingModel;
            }
            return model;
        }

        @Override
        public Set<ModelResourceLocation> keySet() {
            return Collections.unmodifiableSet(visibleLocations);
        }

        @Override
        public boolean containsKey(@Nullable Object key) {
            return visibleLocations.contains(key) || super.containsKey(key);
        }

        @Override
        public Set<Entry<ModelResourceLocation, BakedModel>> entrySet() {
            return new LazyEntrySet(this, visibleLocations);
        }

        @Override
        public void replaceAll(BiFunction<? super ModelResourceLocation,
                ? super BakedModel, ? extends BakedModel> function) {
            DynamicFix.LOGGER.warn("Mod '{}' is calling replaceAll on the model registry. Some hacks "
                    + "will be used to keep this fast, but they may not be 100% compatible.", modId);
            for (ModelResourceLocation location : visibleLocations) {
                // Probe with a null value first: only locations the function
                // actually wants to change are baked and replaced.
                boolean wantsChange;
                try {
                    wantsChange = function.apply(location, null) != null;
                } catch (Throwable failure) {
                    wantsChange = true;
                }
                if (wantsChange) {
                    BakedModel existing = get(location);
                    BakedModel replacement = function.apply(location, existing);
                    if (replacement != existing) {
                        put(location, replacement);
                    }
                }
            }
        }
    }

    /** Entry set over the known locations; values resolve through the map. */
    private static final class LazyEntrySet
            extends AbstractSet<Map.Entry<ModelResourceLocation, BakedModel>> {
        private final Map<ModelResourceLocation, BakedModel> map;
        private final Set<ModelResourceLocation> locations;

        LazyEntrySet(Map<ModelResourceLocation, BakedModel> map,
                     Set<ModelResourceLocation> locations) {
            this.map = map;
            this.locations = locations;
        }

        @Override
        public Iterator<Map.Entry<ModelResourceLocation, BakedModel>> iterator() {
            Iterator<ModelResourceLocation> keys = locations.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return keys.hasNext();
                }

                @Override
                public Map.Entry<ModelResourceLocation, BakedModel> next() {
                    return new LazyEntry(keys.next());
                }
            };
        }

        @Override
        public boolean contains(Object candidate) {
            return candidate instanceof Map.Entry<?, ?> entry && map.containsKey(entry.getKey());
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public boolean removeAll(Collection<?> collection) {
            throw new UnsupportedOperationException();
        }

        private final class LazyEntry implements Map.Entry<ModelResourceLocation, BakedModel> {
            private final ModelResourceLocation location;

            LazyEntry(ModelResourceLocation location) {
                this.location = location;
            }

            @Override
            public ModelResourceLocation getKey() {
                return location;
            }

            @Override
            public BakedModel getValue() {
                return map.get(location);
            }

            @Override
            public BakedModel setValue(BakedModel value) {
                return map.put(location, value);
            }
        }
    }
}
