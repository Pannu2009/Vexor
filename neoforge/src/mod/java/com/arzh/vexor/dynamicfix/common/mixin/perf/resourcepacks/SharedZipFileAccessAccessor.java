package com.arzh.vexor.dynamicfix.common.mixin.perf.resourcepacks;

import net.minecraft.server.packs.FilePackResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.io.File;
import java.util.zip.ZipFile;

/** Access to a pack's shared zip handle and its backing file. */
@Mixin(FilePackResources.SharedZipFileAccess.class)
public interface SharedZipFileAccessAccessor {
    @Invoker("getOrCreateZipFile")
    ZipFile dynamicfix$getOrCreateZipFile();

    @Accessor("file")
    File dynamicfix$getFile();
}
