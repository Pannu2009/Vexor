package com.arzh.vexor.ticktrim.mixin;

import com.arzh.vexor.ticktrim.TickGate;
import com.arzh.vexor.ticktrim.config.TickTrimConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BlockEntityTickerMixin {

    @Shadow
    @Final
    private BlockEntity blockEntity;

    @Unique
    private int vexor$seenRuleVersion = -1;

    @Unique
    private boolean vexor$exempt;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void vexor$onTick(CallbackInfo ci) {
        TickTrimConfig config = TickTrimConfig.get();
        if (!config.enableBlockEntities) {
            return;
        }
        Level level = blockEntity.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        int ruleVersion = TickTrimConfig.BLOCK_ENTITY_RULE_VERSION.get();
        if (vexor$seenRuleVersion != ruleVersion) {
            vexor$exempt = config.isExempt(blockEntity);
            vexor$seenRuleVersion = ruleVersion;
        }
        if (vexor$exempt) {
            return;
        }
        BlockPos pos = blockEntity.getBlockPos();
        long packedChunk = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        if (!TickGate.INSTANCE.blockEntitiesMayTick(level, packedChunk)) {
            ci.cancel();
        }
    }
}
