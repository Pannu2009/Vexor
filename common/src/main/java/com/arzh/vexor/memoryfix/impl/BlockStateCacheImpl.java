package com.arzh.vexor.memoryfix.impl;

import com.arzh.vexor.chroniccache.WeakCanonicalMap;
import com.arzh.vexor.memoryfix.ducks.BlockStateCacheAccess;
import com.arzh.vexor.memoryfix.hash.ArrayVoxelShapeHash;
import com.arzh.vexor.memoryfix.hash.VoxelShapeHash;
import com.arzh.vexor.memoryfix.mixin.accessors.ArrayVSAccess;
import com.arzh.vexor.memoryfix.mixin.accessors.SliceShapeAccess;
import com.arzh.vexor.memoryfix.util.Constants;
import net.minecraft.world.level.block.state.BlockBehaviour.BlockStateBase;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.Arrays;

public final class BlockStateCacheImpl {
    // Bounded weak tables: equal shapes/flag arrays collapse to one shared
    // instance, held only while some block state's cache uses it. The old
    // strong maps pinned every distinct shape for the life of the process,
    // across world and datapack reloads. Caps are far above the distinct
    // shape count of vanilla plus large packs; hitting one just leaves
    // that state's shape unshared.
    private static final WeakCanonicalMap<ShapeKey, VoxelShape> COLLISION_SHAPES =
            new WeakCanonicalMap<>(32_768);
    private static final WeakCanonicalMap<ShapeKey, OcclusionEntry> OCCLUSION_SHAPES =
            new WeakCanonicalMap<>(32_768);
    private static final WeakCanonicalMap<FlagKey, boolean[]> FACE_STURDY_ARRAYS =
            new WeakCanonicalMap<>(4_096);
    private static final ThreadLocal<BlockStateCacheAccess> PREVIOUS_CACHE = new ThreadLocal<>();
    private static volatile MethodHandle cacheGetter;

    private BlockStateCacheImpl() {
    }

    public static void deduplicateCachePre(BlockStateBase state) {
        PREVIOUS_CACHE.set(readCache(state));
    }

    public static void deduplicateCachePost(BlockStateBase state) {
        // Always clear, even on the null path: a stale ThreadLocal entry
        // would pin the previous state's cache on this thread.
        BlockStateCacheAccess previous = PREVIOUS_CACHE.get();
        PREVIOUS_CACHE.remove();
        BlockStateCacheAccess fresh = readCache(state);
        if (fresh == null) {
            return;
        }
        shareCollisionShape(fresh, previous);
        shareOcclusionShapes(fresh, previous);
        shareFaceSturdy(fresh, previous);
    }

    private static void shareCollisionShape(BlockStateCacheAccess fresh,
                                            @Nullable BlockStateCacheAccess previous) {
        VoxelShape freshShape = fresh.getCollisionShape();
        VoxelShape kept;
        if (previous != null && VoxelShapeHash.INSTANCE.equals(previous.getCollisionShape(), freshShape)) {
            kept = previous.getCollisionShape();
        } else if (freshShape instanceof ArrayVSAccess) {
            kept = COLLISION_SHAPES.putIfAbsentCanonical(new ShapeKey(freshShape), freshShape);
        } else {
            kept = freshShape;
        }
        adoptInternals(kept, freshShape);
        fresh.setCollisionShape(kept);
    }

    private static void shareOcclusionShapes(BlockStateCacheAccess fresh,
                                             @Nullable BlockStateCacheAccess previous) {
        VoxelShape freshDelegate = delegateOf(fresh.getOcclusionShapes());
        if (freshDelegate == null) {
            return;
        }
        OcclusionEntry kept = null;
        if (previous != null) {
            VoxelShape previousDelegate = delegateOf(previous.getOcclusionShapes());
            if (VoxelShapeHash.INSTANCE.equals(freshDelegate, previousDelegate)) {
                kept = new OcclusionEntry(previousDelegate, previous.getOcclusionShapes());
            }
        }
        if (kept == null) {
            OcclusionEntry candidate = new OcclusionEntry(freshDelegate, fresh.getOcclusionShapes());
            kept = OCCLUSION_SHAPES.putIfAbsentCanonical(new ShapeKey(freshDelegate), candidate);
        }
        adoptInternals(kept.delegate, freshDelegate);
        fresh.setOcclusionShapes(kept.occlusionShapes);
    }

    private static void shareFaceSturdy(BlockStateCacheAccess fresh,
                                        @Nullable BlockStateCacheAccess previous) {
        boolean[] freshFlags = fresh.getFaceSturdy();
        boolean[] kept;
        if (previous != null && Arrays.equals(previous.getFaceSturdy(), freshFlags)) {
            kept = previous.getFaceSturdy();
        } else {
            kept = FACE_STURDY_ARRAYS.putIfAbsentCanonical(new FlagKey(freshFlags), freshFlags);
        }
        fresh.setFaceSturdy(kept);
    }

    private static void adoptInternals(VoxelShape kept, VoxelShape fresh) {
        if (kept instanceof ArrayVoxelShape keptArray && fresh instanceof ArrayVoxelShape freshArray) {
            replaceInternals(keptArray, freshArray);
        }
    }

    public static void replaceInternals(ArrayVoxelShape toKeep, ArrayVoxelShape toReplace) {
        if (toKeep == toReplace) {
            return;
        }
        ArrayVSAccess source = (ArrayVSAccess) toKeep;
        ArrayVSAccess target = (ArrayVSAccess) toReplace;
        target.setXPoints(source.getXPoints());
        target.setYPoints(source.getYPoints());
        target.setZPoints(source.getZPoints());
        target.setFaces(source.getFaces());
        target.setShape(source.getShape());
    }

    @Nullable
    private static VoxelShape delegateOf(@Nullable VoxelShape[] occlusionShapes) {
        if (occlusionShapes != null) {
            for (VoxelShape side : occlusionShapes) {
                if (side instanceof SliceShapeAccess slice) {
                    return slice.getDelegate();
                }
            }
        }
        return null;
    }

    @Nullable
    private static BlockStateCacheAccess readCache(BlockStateBase state) {
        try {
            return (BlockStateCacheAccess) cacheGetter().invoke(state);
        } catch (Throwable throwable) {
            throw new RuntimeException(throwable);
        }
    }

    private static MethodHandle cacheGetter() {
        MethodHandle getter = cacheGetter;
        if (getter == null) {
            synchronized (BlockStateCacheImpl.class) {
                getter = cacheGetter;
                if (getter == null) {
                    try {
                        Field field = BlockStateBase.class.getDeclaredField(
                                Constants.PLATFORM_HOOKS.computeBlockstateCacheFieldName());
                        field.setAccessible(true);
                        getter = MethodHandles.lookup().unreflectGetter(field);
                    } catch (NoSuchFieldException | IllegalAccessException e) {
                        throw new RuntimeException(e);
                    }
                    cacheGetter = getter;
                }
            }
        }
        return getter;
    }

    private record ShapeKey(VoxelShape shape) {
        @Override
        public boolean equals(Object other) {
            return other instanceof ShapeKey that
                    && VoxelShapeHash.INSTANCE.equals(this.shape, that.shape);
        }

        @Override
        public int hashCode() {
            return shape instanceof ArrayVSAccess array
                    ? ArrayVoxelShapeHash.INSTANCE.hashCode(array)
                    : VoxelShapeHash.INSTANCE.hashCode(shape);
        }
    }

    private record OcclusionEntry(VoxelShape delegate, VoxelShape[] occlusionShapes) {
    }

    private record FlagKey(boolean[] flags) {
        @Override
        public boolean equals(Object other) {
            return other instanceof FlagKey that && Arrays.equals(this.flags, that.flags);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(flags);
        }
    }
}
