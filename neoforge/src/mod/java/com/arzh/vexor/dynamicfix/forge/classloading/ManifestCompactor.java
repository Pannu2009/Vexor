package com.arzh.vexor.dynamicfix.forge.classloading;

import cpw.mods.jarhandling.impl.Jar;
import net.neoforged.fml.loading.LoadingModList;

import java.util.HashSet;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Drops manifest sections that carry nothing but signature digests. They are
 * dead weight for unsigned jars; signed jars keep theirs, because some mods
 * verify their own manifest at runtime. The game jar is exempt from that
 * protection.
 */
public class ManifestCompactor {
    private static final Set<Attributes.Name> DIGEST_NAMES = Set.of(
            new Attributes.Name("SHA-256-Digest"),
            new Attributes.Name("SHA-384-Digest"));

    public static void compactManifests() {
        for (var modFile : LoadingModList.get().getModFiles()) {
            if (modFile.getFile().getSecureJar() instanceof Jar jar) {
                boolean gameJar = modFile.getMods().stream()
                        .anyMatch(mod -> mod.getModId().equals("minecraft"));
                compactOne(jar, gameJar);
            }
        }
    }

    private static void compactOne(Jar jar, boolean gameJar) {
        if (jar.getManifestSigners() != null && !gameJar) {
            return;
        }
        Manifest manifest = jar.moduleDataProvider().getManifest();
        if (manifest == null) {
            return;
        }
        var sections = manifest.getEntries();
        for (String sectionName : new HashSet<>(sections.keySet())) {
            Attributes attributes = sections.get(sectionName);
            if (attributes == null || carriesOnlyDigests(attributes)) {
                sections.remove(sectionName);
            }
        }
    }

    private static boolean carriesOnlyDigests(Attributes attributes) {
        return attributes.keySet().stream()
                .allMatch(name -> name != null && DIGEST_NAMES.contains(name));
    }
}
