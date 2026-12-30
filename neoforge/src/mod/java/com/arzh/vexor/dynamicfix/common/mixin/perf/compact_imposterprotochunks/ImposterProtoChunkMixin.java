package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_imposterprotochunks;

import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An imposter proto-chunk delegates to a real level chunk, so after
 * construction its section array and sky-light sources are replaced with
 * the wrapped chunk's instances rather than fresh duplicates.
 */
@Mixin(ImposterProtoChunk.class)
public abstract class ImposterProtoChunkMixin extends ChunkAccessMixin {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$shareWrappedState(LevelChunk wrapped, boolean allowWrites, CallbackInfo ci) {
        this.sections = wrapped.getSections();
        this.skyLightSources = wrapped.getSkyLightSources();
    }
}
