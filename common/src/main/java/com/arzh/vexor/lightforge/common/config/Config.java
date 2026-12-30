package com.arzh.vexor.lightforge.common.config;

import com.arzh.vexor.lightforge.common.thread.SchedulingUtil;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

public final class Config {

    public static final int PARALLELISM = load();

    private Config() {
    }

    public static void init() {
        // Touching the class runs the static load above.
    }

    private static int defaultParallelism() {
        return Math.max(1, Runtime.getRuntime().availableProcessors() / 3);
    }

    private static int load() {
        if (SchedulingUtil.isExternallyManaged()) {
            return defaultParallelism();
        }
        Path path = FMLPaths.CONFIGDIR.get().resolve("vexor-light.properties");
        Properties stored = new Properties();
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                stored.load(in);
            } catch (IOException ignored) {
                // Fall through to defaults; the file is rewritten below.
            }
        }
        int parallelism = parsePositive(stored.getProperty("parallelism"));
        if (parallelism < 1) {
            parallelism = defaultParallelism();
        }
        parallelism = Math.max(1, Math.min(parallelism,
                Runtime.getRuntime().availableProcessors()));
        Properties out = new Properties();
        out.setProperty("parallelism", Integer.toString(parallelism));
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream stream = Files.newOutputStream(path,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                out.store(stream, "Configuration file for vexor");
            }
        } catch (IOException ignored) {
            // A read-only config directory must not stop the game starting.
        }
        return parallelism;
    }

    private static int parsePositive(String value) {
        if (value == null) {
            return -1;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
