package com.arzh.vexor.dynamicfix.common.mixin.bugfix.chunk_deadlock;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.gameevent.GameEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Mounting fires a game event, which can synchronously load the chunk the
 * vehicle sits in and deadlock against chunk loading already in progress.
 * When that chunk is not loaded yet, the event is dropped instead.
 */
@Mixin(Entity.class)
public class EntityMixin {

    @WrapWithCondition(
            method = "addPassenger",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;gameEvent(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/Entity;)V"))
    private boolean dynamicfix$skipMountEventWhenChunkAbsent(Entity vehicle, Holder<GameEvent> event, Entity passenger) {
        if (!(vehicle.level() instanceof ServerLevel serverLevel)) {
            return true;
        }
        ChunkPos pos = vehicle.chunkPosition();
        boolean chunkPresent = serverLevel.getChunkSource().getChunkNow(pos.x, pos.z) != null;
        if (chunkPresent) {
            return true;
        }
        DynamicFix.LOGGER.warn(
                "Skipped emitting ENTITY_MOUNT game event for entity {} as it would cause deadlock",
                vehicle.toString());
        return false;
    }
}
