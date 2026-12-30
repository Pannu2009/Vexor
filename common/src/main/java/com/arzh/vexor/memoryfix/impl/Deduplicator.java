package com.arzh.vexor.memoryfix.impl;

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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class Deduplicator {
    private static final Map<String, String> VARIANTS = new ConcurrentHashMap<>();
    private static final Map<List<Pair<Predicate<BlockState>, BakedModel>>, MultiPartBakedModel> MULTIPART_MODELS =
            new ConcurrentHashMap<>();
    private static final Map<List<Predicate<BlockState>>, Predicate<BlockState>> OR_PREDICATES =
            new ConcurrentHashMap<>();
    private static final Map<List<Predicate<BlockState>>, Predicate<BlockState>> AND_PREDICATES =
            new ConcurrentHashMap<>();
    private static final Map<VertexData, int[]> QUAD_VERTICES = new ConcurrentHashMap<>();

    private Deduplicator() {
    }

    public static String deduplicateVariant(String variant) {
        String existing = VARIANTS.putIfAbsent(variant, variant);
        return existing != null ? existing : variant;
    }

    public static MultiPartBakedModel makeMultipartModel(
            List<Pair<Predicate<BlockState>, BakedModel>> selectors) {
        return MULTIPART_MODELS.computeIfAbsent(selectors, MultiPartBakedModel::new);
    }

    public static Predicate<BlockState> or(List<Predicate<BlockState>> list) {
        return OR_PREDICATES.computeIfAbsent(list, PredicateHelper::or);
    }

    public static Predicate<BlockState> and(List<Predicate<BlockState>> list) {
        return AND_PREDICATES.computeIfAbsent(list, PredicateHelper::and);
    }

    public static void deduplicate(BakedQuad quad) {
        int[] vertices = quad.getVertices();
        int[] canonical = QUAD_VERTICES.computeIfAbsent(new VertexData(vertices), key -> key.data);
        if (canonical != vertices) {
            ((BakedQuadAccess) quad).setVertices(canonical);
        }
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
                        VARIANTS.clear();
                        MULTIPART_MODELS.clear();
                        OR_PREDICATES.clear();
                        AND_PREDICATES.clear();
                        QUAD_VERTICES.clear();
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
