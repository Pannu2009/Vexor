package com.arzh.vexor.cullforge.utils;

import com.arzh.vexor.chronicextra.ChronicExtraOptions;
import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.block.LeavesCulling;
import com.arzh.vexor.cullforge.api.blockstate.StateCulling;
import com.arzh.vexor.cullforge.api.blockstate.StateCullingShapeCache;
import it.unimi.dsi.fastutil.objects.Object2ByteLinkedOpenHashMap;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Optional;

public class CullingUtils {
    public static final RandomSource RANDOM = RandomSource.createNewThreadLocalInstance();

    public static boolean shouldDrawSideCulling(BlockState thisState, BlockGetter world, BlockPos thisPos,
                                                Direction side, BlockPos sidePos) {
        BlockState sideState = world.getBlockState(sidePos);
        if (thisState.skipRendering(sideState, side)) {
            return false;
        }
        StateCulling thisCulling = (StateCulling) thisState;
        if (thisCulling.cullforge$usesCustomShouldDrawFace()) {
            Optional<Boolean> custom = thisCulling.cullforge$customShouldDrawFace(world, sideState, thisPos, sidePos, side);
            if (custom.isPresent()) {
                return custom.get();
            }
        }
        StateCulling sideCulling = (StateCulling) sideState;
        boolean attempt = sideState.canOcclude()
                || (sideState.getRenderShape() != RenderShape.INVISIBLE
                && thisCulling.cullforge$shouldAttemptToCull(side, world, thisPos)
                && sideCulling.cullforge$shouldAttemptToCull(side.getOpposite(), world, sidePos)
                && sideCulling.cullforge$shouldAttemptToCullAgainst(null, world, sidePos));
        if (sideCulling.cullforge$canCull() && attempt) {
            return faceShapeAllowsDraw(thisState, sideState, side);
        }
        return true;
    }

    private static boolean faceShapeAllowsDraw(BlockState thisState, BlockState sideState, Direction side) {
        if (((StateCulling) sideState).cullforge$cantCullAgainst(side)) {
            return true;
        }
        VoxelShape sideShape = ((StateCullingShapeCache) sideState)
                .cullforge$getFaceCullingShape(side.getOpposite());
        if (sideShape == Shapes.empty() || sideShape.isEmpty()) {
            return true;
        }
        VoxelShape thisShape = ((StateCullingShapeCache) thisState).cullforge$getFaceCullingShape(side);
        if (thisShape == Shapes.empty() || thisShape.isEmpty()) {
            return true;
        }
        Block.BlockStatePairKey key = new Block.BlockStatePairKey(thisState, sideState, side);
        Object2ByteLinkedOpenHashMap<Block.BlockStatePairKey> cache = Block.OCCLUSION_CACHE.get();
        byte cached = cache.getAndMoveToFirst(key);
        if (cached != 127) {
            return cached != 0;
        }
        boolean draw = Shapes.joinIsNotEmpty(thisShape, sideShape, BooleanOp.ONLY_FIRST);
        if (cache.size() == 2048) {
            cache.removeLastByte();
        }
        cache.putAndMoveToFirst(key, (byte) (draw ? 1 : 0));
        return draw;
    }

    public static boolean areLeavesOpaque() {
        GraphicsStatus mode = Minecraft.getInstance().options.graphicsMode().get();
        if (CompatUtils.IS_vexor_RENDERER_LOADED) {
            return !ChronicExtraOptions.get().quality.leavesQuality.isFancy(mode);
        }
        return mode.getId() < GraphicsStatus.FANCY.getId();
    }

    private static boolean leafLikeOrFullFace(BlockState state, Direction face) {
        if (state.getBlock() instanceof LeavesCulling) {
            return true;
        }
        return state.canOcclude()
                && ((StateCullingShapeCache) state).cullforge$getFaceCullingShape(face) == Shapes.block();
    }

    public static Optional<Boolean> shouldDrawFaceCheck(BlockGetter view, BlockState sideState,
                                                        BlockPos thisPos, BlockPos sidePos, Direction side) {
        if (!leafLikeOrFullFace(sideState, side.getOpposite())) {
            return Optional.of(true);
        }
        boolean surrounded = true;
        for (Direction direction : DirectionUtils.DIRECTIONS) {
            if (direction == side) {
                continue;
            }
            BlockState neighbour = view.getBlockState(thisPos.relative(direction));
            surrounded &= leafLikeOrFullFace(neighbour, direction.getOpposite());
        }
        return surrounded ? Optional.of(false) : Optional.empty();
    }

    public static Optional<Boolean> shouldDrawFaceGap(BlockGetter view, BlockState sideState,
                                                      BlockPos sidePos, Direction side) {
        Direction opposite = side.getOpposite();
        if (leafLikeOrFullFace(sideState, opposite)) {
            int scanLimit = 5 - CullForge.CONFIG.leavesCullingAmount;
            for (int step = 1; step < scanLimit; step++) {
                BlockState state = view.getBlockState(sidePos.relative(side, step));
                if (state == null || !leafLikeOrFullFace(state, opposite)) {
                    return Optional.of(false);
                }
            }
        }
        return Optional.of(true);
    }

    public static Optional<Boolean> shouldDrawFaceDepth(BlockGetter view, BlockState sideState,
                                                        BlockPos sidePos, Direction side) {
        if (!leafLikeOrFullFace(sideState, side.getOpposite())) {
            return Optional.of(true);
        }
        for (int step = 1; step < CullForge.CONFIG.leavesCullingAmount + 1; step++) {
            BlockState state = view.getBlockState(sidePos.relative(side, step));
            if (state == null || state.isAir()) {
                return Optional.of(true);
            }
        }
        return Optional.of(false);
    }

    public static Optional<Boolean> shouldDrawFaceRandom(BlockGetter view, BlockState sideState,
                                                         BlockPos sidePos, Direction side) {
        if (leafLikeOrFullFace(sideState, side.getOpposite())
                && RANDOM.nextIntBetweenInclusive(1, CullForge.CONFIG.leavesCullingAmount + 1) == 1) {
            return Optional.of(false);
        }
        return Optional.of(true);
    }

    private static boolean fullFaceBehind(BlockGetter level, BlockPos pos, Direction face) {
        BlockState state = level.getBlockState(pos);
        return state.canOcclude()
                && ((StateCullingShapeCache) state).cullforge$getFaceCullingShape(face) == Shapes.block();
    }

    public static boolean shouldCullBack(ItemFrame frame) {
        Direction facing = frame.getDirection();
        return fullFaceBehind(frame.level(), frame.getPos().relative(facing.getOpposite()), facing);
    }

    public static boolean shouldShowMapFace(Direction facingDir, Vec3 framePos, Vec3 cameraPos) {
        if (!CullForge.CONFIG.itemFrameMapCulling) {
            return true;
        }
        switch (facingDir) {
            case DOWN:
                return cameraPos.y <= framePos.y;
            case UP:
                return cameraPos.y >= framePos.y;
            case NORTH:
                return cameraPos.z <= framePos.z;
            case SOUTH:
                return cameraPos.z >= framePos.z;
            case WEST:
                return cameraPos.x <= framePos.x;
            case EAST:
                return cameraPos.x >= framePos.x;
            default:
                return true;
        }
    }

    public static boolean shouldHideWallSignText(Direction facingDir, Vec3 framePos, Vec3 cameraPos) {
        switch (facingDir) {
            case NORTH:
                return cameraPos.z > framePos.z;
            case SOUTH:
                return cameraPos.z < framePos.z;
            case WEST:
                return cameraPos.x > framePos.x;
            case EAST:
                return cameraPos.x < framePos.x;
            default:
                return false;
        }
    }

    public static boolean shouldCullPaintingBack(BlockPos paintingPos, Direction oppositeDir) {
        return fullFaceBehind(Minecraft.getInstance().level, paintingPos.relative(oppositeDir, 1), oppositeDir);
    }
}
