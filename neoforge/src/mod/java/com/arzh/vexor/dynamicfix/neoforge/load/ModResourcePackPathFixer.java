package com.arzh.vexor.dynamicfix.neoforge.load;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.locating.IModFile;

import java.nio.file.Path;
import java.util.IdentityHashMap;

/**
 * Reverse lookup from a mod file's root path to the mod file itself, built
 * once on first use. Paths are compared by identity, matching how the
 * loader hands the same Path objects around.
 */
public class ModResourcePackPathFixer {
    private static final IdentityHashMap<Path, IModFile> BY_ROOT_PATH = new IdentityHashMap<>();

    public static synchronized IModFile getModFileByRootPath(Path path) {
        if (BY_ROOT_PATH.isEmpty()) {
            ModList.get().getModFiles().forEach(info ->
                    BY_ROOT_PATH.put(info.getFile().getFilePath(), info.getFile()));
        }
        return BY_ROOT_PATH.get(path);
    }
}
