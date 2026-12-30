package com.arzh.vexor.chronicdisk;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Hard boundary for ChronicDisk: this layer stores only reusable derived
 * data (recomputable caches). It must never store, or live inside, a world
 * save. Anything that looks like save data is refused, not cached.
 */
public final class DerivedDataGuard {

    private static final Set<String> FORBIDDEN_SEGMENTS = Set.of(
            "world", "worlds", "save", "saves", "region", "playerdata",
            "level", "entities", "poi", "advancements", "stats", "datapacks");
    private static final Set<String> FORBIDDEN_SUFFIXES = Set.of(
            ".dat", ".dat_old", ".mca", ".mcr", ".nbt");

    private DerivedDataGuard() {
    }

    /** Reject a namespace / logical key that names world-save material. */
    public static void checkKey(String namespace, String logicalKey) {
        checkText("namespace", namespace);
        checkText("logicalKey", logicalKey);
    }

    private static void checkText(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        String lower = value.toLowerCase(Locale.ROOT);
        for (String suffix : FORBIDDEN_SUFFIXES) {
            if (lower.endsWith(suffix)) {
                throw new IllegalArgumentException(
                        field + " looks like world-save data (" + suffix + "): " + value);
            }
        }
        for (String segment : lower.split("[^a-z0-9]+")) {
            if (FORBIDDEN_SEGMENTS.contains(segment)) {
                throw new IllegalArgumentException(
                        field + " looks like world-save data (segment '" + segment + "'): " + value);
            }
        }
        if (lower.contains("..") || lower.contains("/") || lower.contains("\\")) {
            throw new IllegalArgumentException(field + " must not contain a path: " + value);
        }
    }

    /**
     * Reject a cache root that is, or sits inside, a world save directory
     * (detected by the save markers level.dat / region / playerdata).
     */
    public static void checkRoot(Path root) {
        Path abs = root.toAbsolutePath().normalize();
        if (abs.getParent() == null) {
            throw new IllegalArgumentException("cache root must not be a filesystem root: " + abs);
        }
        for (Path dir = abs; dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve("level.dat"))
                    || Files.isDirectory(dir.resolve("region"))
                    || Files.isDirectory(dir.resolve("playerdata"))) {
                // The cache root itself, or any ancestor, being a save dir
                // means derived data would be written into a world save.
                // Only flag ancestors that actually contain the root path
                // below a save marker; the loop already guarantees that.
                if (dir.equals(abs) || abs.startsWith(dir)) {
                    throw new IllegalArgumentException(
                            "cache root is inside a world save, refusing: " + abs
                                    + " (save marker in " + dir + ")");
                }
            }
            // Stop climbing once we leave plausible save territory: check
            // the root and its immediate parents only, so a stray marker
            // high in the tree (e.g. home) does not block everything.
            if (abs.getNameCount() - dir.getNameCount() >= 3) {
                break;
            }
        }
    }
}
