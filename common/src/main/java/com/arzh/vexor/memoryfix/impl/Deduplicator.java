package com.arzh.vexor.memoryfix.impl;

import com.arzh.vexor.chroniccache.DedupCache;
import com.arzh.vexor.chroniccache.WeakCanonicalMap;
import com.arzh.vexor.memoryfix.mixin.accessors.BakedQuadAccess;
import com.arzh.vexor.memoryfix.util.PredicateHelper;
import com.mojang.datafixers.util.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * Shares one canonical instance of equal immutable model data (variant
 * strings, multipart models, condition predicates, baked-quad vertex
 * arrays) instead of keeping a duplicate per block/state that uses it.
 *
 * <p>Every table is a bounded {@link WeakCanonicalMap} (or {@link DedupCache}
 * for strings): entries are held weakly, so a canonical instance lives only
 * while a real owner (model, quad, resource location) holds it, and each
 * table stops storing new entries at its cap instead of growing without
 * limit between resource reloads. Caps are sized well above vanilla plus
 * large modpacks; hitting one only means that value stays unshared, never
 * that behaviour changes. The reload listener still clears everything so a
 * reload starts from a clean slate.
 */
public final class Deduplicator {
    private static final DedupCache<String> VARIANTS = new DedupCache<>("memoryfix-variants", 8_192);
    private static final WeakCanonicalMap<List<Pair<Predicate<BlockState>, BakedModel>>, MultiPartBakedModel>
            MULTIPART_MODELS = new WeakCanonicalMap<>(16_384);
    private static final WeakCanonicalMap<List<Predicate<BlockState>>, Predicate<BlockState>>
            OR_PREDICATES = new WeakCanonicalMap<>(16_384);
    private static final WeakCanonicalMap<List<Predicate<BlockState>>, Predicate<BlockState>>
            AND_PREDICATES = new WeakCanonicalMap<>(16_384);
    private static final WeakCanonicalMap<VertexData, int[]> QUAD_VERTICES =
            new WeakCanonicalMap<>(131_072);

    private static final Predicate<BlockState> ALWAYS_TRUE = state -> true;
    private static final Predicate<BlockState> ALWAYS_FALSE = state -> false;
    private static final int[] EMPTY_VERTICES = new int[0];

    private Deduplicator() {
    }

    public static String deduplicateVariant(String variant) {
        return VARIANTS.intern(variant);
    }

    public static MultiPartBakedModel makeMultipartModel(
            List<Pair<Predicate<BlockState>, BakedModel>> selectors) {
        // Immutable copy as both key and constructor argument: the model
        // holds the key alive (so the weak entry lives as long as the model
        // does), the builder's own list can be reused/mutated afterwards
        // without corrupting the key's hash, and no oversized builder
        // backing array is retained.
        List<Pair<Predicate<BlockState>, BakedModel>> key = List.copyOf(selectors);
        return MULTIPART_MODELS.canonicalize(key, () -> new MultiPartBakedModel(key));
    }

    public static Predicate<BlockState> or(List<Predicate<BlockState>> list) {
        if (list.isEmpty()) {
            return ALWAYS_FALSE;
        }
        if (list.size() == 1) {
            return list.get(0);
        }
        // List.copyOf of an already-immutable list returns it unchanged, so
        // the predicate lambda captures the key itself and keeps the weak
        // entry alive exactly as long as the shared predicate is in use.
        List<Predicate<BlockState>> key = List.copyOf(list);
        return OR_PREDICATES.canonicalize(key, () -> PredicateHelper.or(key));
    }

    public static Predicate<BlockState> and(List<Predicate<BlockState>> list) {
        if (list.isEmpty()) {
            return ALWAYS_TRUE;
        }
        if (list.size() == 1) {
            return list.get(0);
        }
        List<Predicate<BlockState>> key = List.copyOf(list);
        return AND_PREDICATES.canonicalize(key, () -> PredicateHelper.and(key));
    }

    public static void deduplicate(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        if (vertices.length == 0) {
            if (vertices != EMPTY_VERTICES) {
                ((BakedQuadAccess) quad).setVertices(EMPTY_VERTICES);
            }
            return;
        }
        // VertexData wraps the array itself: key and value are the same
        // array the quad ends up holding, so the weak entry lives exactly
        // as long as some quad uses that geometry. Vertex arrays must be
        // treated as immutable once baked (vanilla never mutates them).
        int[] canonical = QUAD_VERTICES.putIfAbsentCanonical(new VertexData(vertices), vertices);
        if (canonical != vertices) {
            ((BakedQuadAccess) quad).setVertices(canonical);
        }
    }

    /** Drops every canonical entry; handed-out instances stay valid. */
    public static void clearAll() {
        VARIANTS.clear();
        MULTIPART_MODELS.clear();
        OR_PREDICATES.clear();
        AND_PREDICATES.clear();
        QUAD_VERTICES.clear();
    }

    public static void registerReloadListener() {
        ((ReloadableResourceManager) Minecraft.getInstance().getResourceManager())
                .registerReloadListener(new SimplePreparableReloadListener<Unit>() {
                    @Override
                    protected Unit prepare(@NotNull ResourceManager resourceManager,
                                           @NotNull ProfilerFiller profiler) {
                        return Unit.INSTANCE;
                    }

                    @Override
                    protected void apply(@NotNull Unit prepared,
                                         @NotNull ResourceManager resourceManager,
                                         @NotNull ProfilerFiller profiler) {
                        clearAll();
                    }
                });
    }

    private record VertexData(int[] data) {
        @Override
        public boolean equals(Object other) {
            return other instanceof VertexData that && Arrays.equals(this.data, that.data);
        }

        @Override
        public int hashCode() {
            int result = data.length;
            for (int value : data) {
                int mixed = value * 0x9E3779B1;
                mixed ^= mixed >>> 16;
                result = 31 * result + mixed;
            }
            return result;
        }
    }
}
