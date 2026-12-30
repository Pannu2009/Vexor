package com.arzh.vexor.swiftdraw.neoforge;

import com.arzh.vexor.swiftdraw.service.PlatformService;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;

import java.nio.file.Path;
import java.util.Optional;

/** NeoForge-backed {@link PlatformService}, registered via ServiceLoader. */
public class NeoForgePlatformService implements PlatformService {

    @Override
    public Path getConfigDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public Optional<String> getModVersion(String id) {
        if (ModList.get() != null) {
            return ModList.get().getModContainerById(id)
                .map(container -> container.getModInfo().getVersion().toString());
        }
        // Very early calls (before the mod list is built) go through the
        // loading mod list instead.
        return Optional.ofNullable(FMLLoader.getLoadingModList().getModFileById(id))
            .map(ModFileInfo::versionString);
    }
}
