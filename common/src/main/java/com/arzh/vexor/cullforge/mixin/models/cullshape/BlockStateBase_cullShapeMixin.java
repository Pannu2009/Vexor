package com.arzh.vexor.cullforge.mixin.models.cullshape;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.blockstate.StateCullingShapeCache;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.utils.DirectionUtils;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Arrays;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBase_cullShapeMixin implements StateCullingShapeCache {

    @Shadow
    @Final
    private boolean canOcclude;

    @Shadow
    protected abstract BlockState asState();

    @Shadow
    public abstract Block getBlock();

    @Unique
    private static final VoxelShape[] cullforge$ALL_EMPTY = cullforge$filledWith(Shapes.empty());

    @Unique
    private static final VoxelShape[] cullforge$ALL_FULL = cullforge$filledWith(Shapes.block());

    @Unique
    private VoxelShape[] cullforge$faceShapes = cullforge$ALL_EMPTY;

    @Unique
    private static VoxelShape[] cullforge$filledWith(VoxelShape shape) {
        VoxelShape[] faces = new VoxelShape[DirectionUtils.DIRECTIONS.length];
        Arrays.fill(faces, shape);
        return faces;
    }

    @Override
    public void cullforge$initShapeCache() {
        VoxelShape shape = this.cullforge$resolveShape();
        this.cullforge$faceShapes = cullforge$splitByFace(shape);
        this.cullforge$applyFaceOptOuts();
    }

    @Unique
    private VoxelShape cullforge$resolveShape() {
        if (!this.canOcclude && CullForge.blockRenderManager != null) {
            BakedModel model = CullForge.blockRenderManager.getBlockModel(this.asState());
            if (model != null) {
                VoxelShape fromModel = ((BakedOpacity) model).cullforge$getCullingShape(this.asState());
                if (fromModel != null) {
                    return fromModel;
                }
            }
        }
        VoxelShape occlusion = this.getBlock().getOcclusionShape(
                this.asState(), EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return occlusion == null ? Shapes.empty() : occlusion;
    }

    @Unique
    private static VoxelShape[] cullforge$splitByFace(VoxelShape shape) {
        if (shape == Shapes.empty() || shape.isEmpty()) {
            return cullforge$ALL_EMPTY;
        }
        if (Block.isShapeFullBlock(shape)) {
            return cullforge$ALL_FULL;
        }
        VoxelShape[] faces = new VoxelShape[DirectionUtils.DIRECTIONS.length];
        for (Direction direction : DirectionUtils.DIRECTIONS) {
            faces[direction.ordinal()] = shape.getFaceShape(direction);
        }
        return faces;
    }

    @Unique
    private void cullforge$applyFaceOptOuts() {
        // Other mods can disable occlusion for one face through
        // getFaceOcclusionShape; honour that on top of the cached shape.
        if (!this.canOcclude || this.cullforge$faceShapes == cullforge$ALL_EMPTY) {
            return;
        }
        VoxelShape[] edited = null;
        for (Direction direction : DirectionUtils.DIRECTIONS) {
            if (this.cullforge$faceShapes[direction.ordinal()].isEmpty()) {
                continue;
            }
            VoxelShape faceShape = this.asState().getFaceOcclusionShape(
                    EmptyBlockGetter.INSTANCE, BlockPos.ZERO, direction);
            if (!faceShape.isEmpty()) {
                continue;
            }
            if (edited == null) {
                // Never mutate the shared full-block array.
                edited = this.cullforge$faceShapes == cullforge$ALL_FULL
                        ? this.cullforge$faceShapes.clone()
                        : this.cullforge$faceShapes;
            }
            edited[direction.ordinal()] = Shapes.empty();
        }
        if (edited != null) {
            this.cullforge$faceShapes = edited;
        }
    }

    @Override
    public VoxelShape cullforge$getFaceCullingShape(Direction face) {
        return this.cullforge$faceShapes[face.ordinal()];
    }
}
