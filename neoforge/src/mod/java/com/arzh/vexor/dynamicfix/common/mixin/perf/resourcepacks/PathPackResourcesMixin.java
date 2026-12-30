package com.arzh.vexor.dynamicfix.common.mixin.perf.resourcepacks;

import com.arzh.vexor.dynamicfix.resources.ICachingResourcePack;
import com.arzh.vexor.dynamicfix.resources.PackResourcesCacheEngine;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PathPackResources;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;

/** Attaches a lazily built resource index to folder-based packs. */
@Mixin(value = PathPackResources.class, priority = 1100)
public abstract class PathPackResourcesMixin implements ICachingResourcePack {

    @Shadow
    @Final
    private Path root;

    @Unique
    private PackResourcesCacheEngine dynamicfix$index;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void dynamicfix$startWithoutIndex(PackLocationInfo location, Path root, CallbackInfo ci) {
        invalidateCache();
    }

    @Unique
    private PackResourcesCacheEngine dynamicfix$indexOrBuild() {
        synchronized (this) {
            if (this.dynamicfix$index == null) {
                this.dynamicfix$index = new PackResourcesCacheEngine(
                        type -> this.root.resolve(type.getDirectory()));
            }
            return this.dynamicfix$index;
        }
    }

    @Override
    public void invalidateCache() {
        this.dynamicfix$index = null;
    }
}
