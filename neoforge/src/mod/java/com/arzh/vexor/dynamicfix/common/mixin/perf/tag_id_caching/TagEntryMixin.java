package com.arzh.vexor.dynamicfix.common.mixin.perf.tag_id_caching;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagEntry;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** The tag-or-element wrapper is immutable per entry, so build it once. */
@Mixin(TagEntry.class)
public class TagEntryMixin {
    @Shadow
    @Final
    private boolean tag;
    @Shadow
    @Final
    private ResourceLocation id;

    @Unique
    private ExtraCodecs.TagOrElementLocation dynamicfix$cachedLocation;

    @Overwrite
    private ExtraCodecs.TagOrElementLocation elementOrTag() {
        ExtraCodecs.TagOrElementLocation cached = dynamicfix$cachedLocation;
        if (cached == null) {
            cached = new ExtraCodecs.TagOrElementLocation(id, tag);
            dynamicfix$cachedLocation = cached;
        }
        return cached;
    }
}
