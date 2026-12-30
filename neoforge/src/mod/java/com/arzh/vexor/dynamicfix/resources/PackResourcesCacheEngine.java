package com.arzh.vexor.dynamicfix.resources;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.util.PackTypeHelper;
import com.google.common.base.Joiner;
import com.google.common.base.Stopwatch;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * An in-memory index of every file in a folder pack, organised as a path
 * trie: pack type, then namespace, then the resource path components. The
 * index is built lazily on first use; afterwards existence checks, namespace
 * listing and resource collection are answered without touching the disk
 * directory structure.
 */
public class PackResourcesCacheEngine {

    private static final Joiner SLASH_JOINER = Joiner.on('/');

    /** Shared instances for path components, which repeat across many files. */
    private static final ConcurrentHashMap<String, String> INTERNED_COMPONENTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String[]> SPLIT_PATH_CACHE = new ConcurrentHashMap<>();

    static class Node {
        /** Null until this node is known to have children (or the trie is frozen). */
        Map<String, Node> children;

        /** Freezes the trie: child maps become immutable, leaves get an empty map. */
        void freeze() {
            if (this.children == null) {
                this.children = Map.of();
                return;
            }
            this.children.values().forEach(Node::freeze);
            this.children = Map.copyOf(this.children);
        }

        void collect(String namespace, Path namespaceRoot, String[] components, int index,
                     int maxDepth, PackResources.ResourceOutput output) {
            if (index > maxDepth) {
                return;
            }
            if (index >= components.length) {
                // The requested path ends here: emit everything below it.
                emit(namespace, namespaceRoot, String.join("/", components), output);
                return;
            }
            String component;
            do {
                component = components[index];
                if (!component.isEmpty()) {
                    break;
                }
                // Empty components consume no depth budget.
                index++;
                maxDepth++;
            } while (true);
            Node child = childNamed(component);
            if (child != null) {
                child.collect(namespace, namespaceRoot, components, index + 1, maxDepth, output);
            }
        }

        void emit(String namespace, Path namespaceRoot, String path, PackResources.ResourceOutput output) {
            if (this.children.isEmpty()) {
                ResourceLocation location = ResourceLocation.fromNamespaceAndPath(namespace, path);
                output.accept(location, () -> Files.newInputStream(namespaceRoot.resolve(path)));
                return;
            }
            this.children.forEach((name, child) ->
                    child.emit(namespace, namespaceRoot, path + "/" + name, output));
        }

        @Nullable
        Node childNamed(String name) {
            return this.children.get(name);
        }
    }

    private final Node trieRoot = new Node();
    private final Map<PackType, Path> rootByType = new Object2ObjectOpenHashMap<>();

    private volatile boolean built;
    private List<Runnable> buildSteps = new ArrayList<>();
    private Path debugPath;

    public PackResourcesCacheEngine(Function<PackType, Path> basePathRetriever) {
        this.debugPath = basePathRetriever.apply(PackType.CLIENT_RESOURCES).toAbsolutePath();
        this.trieRoot.children = new Object2ObjectOpenHashMap<>();
        for (PackType type : PackType.values()) {
            Node typeNode = new Node();
            this.trieRoot.children.put(type.getDirectory(), typeNode);
            Path typeRoot = basePathRetriever.apply(type);
            this.rootByType.put(type, typeRoot);
            this.buildSteps.add(() -> scanInto(typeRoot, typeNode));
        }
        this.buildSteps.add(this.trieRoot::freeze);
    }

    private static void scanInto(Path typeRoot, Node typeNode) {
        try (Stream<Path> walk = Files.find(typeRoot, Integer.MAX_VALUE,
                (path, attributes) -> attributes.isRegularFile())) {
            walk.map(path -> typeRoot.relativize(path.toAbsolutePath()))
                    .filter(PackResourcesCacheEngine::isIndexablePath)
                    .forEach(relative -> insert(typeNode, relative));
        } catch (IOException ignored) {
            // A missing or unreadable root simply indexes as empty.
        }
    }

    private static void insert(Node start, Path relativePath) {
        Node node = start;
        int depth = relativePath.getNameCount();
        for (int i = 0; i < depth; i++) {
            String component = relativePath.getName(i).toString();
            if (i < depth - 1) {
                component = intern(component);
            }
            if (node.children == null) {
                node.children = new Object2ObjectOpenHashMap<>();
            }
            node = node.children.computeIfAbsent(component, unused -> new Node());
        }
    }

    private static boolean isIndexablePath(Path path) {
        if (path.getFileName() == null || path.getNameCount() == 0) {
            return false;
        }
        String joined = SLASH_JOINER.join(path);
        if (joined.isEmpty()) {
            return false;
        }
        for (int i = 0; i < joined.length(); i++) {
            if (!ResourceLocation.validPathChar(joined.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public Set<String> getNamespaces(PackType type) {
        ensureBuilt();
        if (!PackTypeHelper.isVanillaPackType(type)) {
            return null;
        }
        Set<String> namespaces = new ObjectOpenHashSet<>();
        this.trieRoot.childNamed(type.getDirectory()).children.forEach((name, node) -> {
            // Entries without children are files sitting at the top, not namespaces.
            if (!node.children.isEmpty()) {
                namespaces.add(name);
            }
        });
        return namespaces;
    }

    private void runBuildSteps() {
        Stopwatch watch = Stopwatch.createStarted();
        this.buildSteps.forEach(Runnable::run);
        watch.stop();
        DynamicFix.LOGGER.debug("Generated cache for {} in {}", this.debugPath, watch);
        this.debugPath = null;
        this.buildSteps = ImmutableList.of();
    }

    private void ensureBuilt() {
        if (this.built) {
            return;
        }
        synchronized (this) {
            if (!this.built) {
                runBuildSteps();
                this.built = true;
            }
        }
    }

    public boolean hasResource(String[] paths) {
        ensureBuilt();
        Node node = this.trieRoot;
        for (String component : paths) {
            if (component.isEmpty()) {
                continue;
            }
            node = node.children.get(component);
            if (node == null) {
                return false;
            }
        }
        return true;
    }

    public void collectResources(PackType type, String resourceNamespace, String[] components,
                                 int maxDepth, PackResources.ResourceOutput output) {
        if (!PackTypeHelper.isVanillaPackType(type)) {
            throw new IllegalArgumentException("Only vanilla PackTypes are supported");
        }
        ensureBuilt();
        Node typeNode = this.trieRoot.childNamed(type.getDirectory());
        if (typeNode == null) {
            return;
        }
        Node namespaceNode = typeNode.childNamed(resourceNamespace);
        if (namespaceNode == null) {
            return;
        }
        namespaceNode.collect(resourceNamespace,
                this.rootByType.get(type).resolve(resourceNamespace), components, 0, maxDepth, output);
    }

    private static String intern(String component) {
        return INTERNED_COMPONENTS.computeIfAbsent(component, Function.identity());
    }

    private static String[] splitAndIntern(String path) {
        String[] components = path.split("/");
        for (int i = 0; i < components.length; i++) {
            components[i] = intern(components[i]);
        }
        return components;
    }

    public static String[] decomposeCached(String path) {
        return SPLIT_PATH_CACHE.computeIfAbsent(path, PackResourcesCacheEngine::splitAndIntern);
    }
}
