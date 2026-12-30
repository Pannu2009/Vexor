package com.arzh.vexor.dynamicfix.common.mixin.perf.model_optimizations;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.math.Transformation;
import java.util.Objects;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Transformation matrices are hashed constantly; compute the hash once. */
@Mixin(Transformation.class)
@ClientOnlyMixin
public class TransformationMatrixMixin {
    @Shadow
    @Final
    private Matrix4f matrix;

    @Unique
    private Integer dynamicfix$memoisedHash;

    /**
     * @author Vexor DynamicFix
     * @reason Return the memoised matrix hash.
     */
    @Overwrite(remap = false)
    public int hashCode() {
        Integer hash = this.dynamicfix$memoisedHash;
        if (hash == null) {
            hash = Objects.hashCode(this.matrix);
            this.dynamicfix$memoisedHash = hash;
        }
        return hash;
    }
}
