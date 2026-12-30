package com.arzh.vexor.dynamicfix.common.mixin.perf.resourcepacks;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.annotation.RequiresFeatureLevel;
import com.arzh.vexor.dynamicfix.resources.ZipPackIndex;
import java.io.IOException;
import java.util.Set;
import java.util.zip.ZipFile;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zip packs answer namespace and listing queries from a prebuilt index of
 * the archive instead of rescanning entries on every reload. The index is
 * built once, on first use, and dropped when the pack closes.
 */
@Mixin(FilePackResources.class)
@RequiresFeatureLevel(FeatureLevel.BETA)
public class FilePackResourcesMixin {
    @Shadow
    @Final
    private FilePackResources.SharedZipFileAccess zipFileAccess;

    @Unique
    @Nullable
    private volatile ZipPackIndex dynamicfix$index;

    /** Double-checked lazy index; null when the zip cannot be opened or indexed. */
    @Unique
    @Nullable
    private ZipPackIndex dynamicfix$indexOrBuild() {
        ZipPackIndex index = this.dynamicfix$index;
        if (index != null) {
            return index;
        }
        synchronized (this) {
            index = this.dynamicfix$index;
            if (index != null) {
                return index;
            }
            SharedZipFileAccessAccessor access = (SharedZipFileAccessAccessor) this.zipFileAccess;
            if (access.dynamicfix$getOrCreateZipFile() == null) {
                return null;
            }
            try {
                index = new ZipPackIndex(access.dynamicfix$getFile().toPath());
                this.dynamicfix$index = index;
            } catch (IOException failure) {
                DynamicFix.LOGGER.error("Failed to build zip index for {}",
                        access.dynamicfix$getFile(), failure);
            }
            return index;
        }
    }

    @Inject(method = "getNamespaces", at = @At("HEAD"), cancellable = true)
    private void dynamicfix$namespacesFromIndex(PackType type,
            CallbackInfoReturnable<Set<String>> cir) {
        ZipPackIndex index = dynamicfix$indexOrBuild();
        if (index != null) {
            cir.setReturnValue(index.getNamespaces(type));
        }
    }

    @Inject(method = "listResources", at = @At("HEAD"), cancellable = true)
    private void dynamicfix$listFromIndex(PackType packType, String namespace, String path,
            PackResources.ResourceOutput output, CallbackInfo ci) {
        ZipFile zip = ((SharedZipFileAccessAccessor) this.zipFileAccess)
                .dynamicfix$getOrCreateZipFile();
        ZipPackIndex index = dynamicfix$indexOrBuild();
        if (index != null && zip != null) {
            index.listResources(packType, namespace, path, zip, output);
            ci.cancel();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void dynamicfix$dropIndex(CallbackInfo ci) {
        this.dynamicfix$index = null;
    }
}
