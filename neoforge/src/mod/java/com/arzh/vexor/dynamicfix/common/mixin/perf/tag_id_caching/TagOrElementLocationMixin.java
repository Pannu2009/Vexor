package com.arzh.vexor.dynamicfix.common.mixin.perf.tag_id_caching;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** The decorated id string is built once and reused instead of per call. */
@Mixin(ExtraCodecs.TagOrElementLocation.class)
public class TagOrElementLocationMixin {
    @Shadow
    @Final
    private boolean tag;

    @Shadow
    @Final
    private ResourceLocation id;

    @Unique
    private String dynamicfix$decorated;

    /**
     * @author Vexor DynamicFix
     * @reason Memoise the decorated id.
     */
    @Overwrite
    private String decoratedId() {
        String decorated = this.dynamicfix$decorated;
        if (decorated == null) {
            decorated = this.tag ? "#" + this.id : this.id.toString();
            this.dynamicfix$decorated = decorated;
        }
        return decorated;
    }
}
