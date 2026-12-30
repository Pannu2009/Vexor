package com.arzh.vexor.dynamicfix.common.mixin.perf.ticking_chunk_alloc;

import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Collections;
import java.util.Map;

/**
 * Structure references are read every tick; handing out one cached
 * unmodifiable view (or the shared empty map) avoids a fresh wrapper
 * allocation per call.
 */
@Mixin(value = ChunkAccess.class, priority = 800)
public class ChunkAccessMixin {
    @Shadow
    @Final
    private Map<?, ?> structuresRefences;

    @Unique
    private Map<?, ?> dynamicfix$referencesView;

    @Overwrite
    public Map<?, ?> getAllReferences() {
        if (structuresRefences.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<?, ?> view = dynamicfix$referencesView;
        if (view == null) {
            view = Collections.unmodifiableMap(structuresRefences);
            dynamicfix$referencesView = view;
        }
        return view;
    }
}
