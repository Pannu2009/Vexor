package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.core.VexorSettings.QualityPreset;
import com.arzh.vexor.client.render.host.settings.ScreenAdapter;
import com.arzh.vexor.client.render.host.settings.SettingsStore;
import com.arzh.vexor.client.render.host.settings.UnifiedSettings;
import com.arzh.vexor.client.render.screen.OptionCatalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Compatibility shim over {@link SettingsStore}, the one config file
 * format. Keeps the old host stack's public API and its two good
 * behaviours — loading never throws (fail-open; the game must start
 * even with a broken config) and unknown keys survive a round trip —
 * without keeping its second schema or second format.
 *
 * <p>Migration: files written by the old format ({@code schema=},
 * {@code option.<id>=}, {@code renderer.*}, {@code throttle.*}) are
 * detected and mapped onto the one schema on load; saving always
 * writes the current format. Nothing shipped with the old format
 * (runtime NOT_RUN), so this is belt-and-braces for dev configs.
 *
 * <p>{@link #loadFailures()} counts diagnostics from the last loads:
 * unreadable files, malformed legacy lines, and unknown keys. It is a
 * counter for logs/tests, not an error the caller must handle.
 */
public final class ConfigStore {

    /** Old-format header, recognised on load; never written any more. */
    public static final String HEADER = "# vexor config";

    private final AtomicLong loadFailures = new AtomicLong();
    private final AtomicLong saveFailures = new AtomicLong();

    public long loadFailures() {
        return loadFailures.get();
    }

    public long saveFailures() {
        return saveFailures.get();
    }

    public HostConfig readConfig(Path file) {
        Objects.requireNonNull(file, "file");
        if (!Files.isRegularFile(file)) {
            return new HostConfig();
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            loadFailures.incrementAndGet();
            return new HostConfig();
        }
        if (looksLegacy(lines)) {
            return readLegacy(lines);
        }
        try {
            UnifiedSettings settings = SettingsStore.load(file);
            loadFailures.addAndGet(settings.unknownKeys.size());
            return new HostConfig(settings);
        } catch (IOException | RuntimeException e) {
            loadFailures.incrementAndGet();
            return new HostConfig();
        }
    }

    private static boolean looksLegacy(List<String> lines) {
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("option.") || line.startsWith("renderer.")
                    || line.startsWith("throttle.") || line.startsWith("schema=")) {
                return true;
            }
        }
        return false;
    }

    /** Map an old-format file onto the one schema; never throws. */
    private HostConfig readLegacy(List<String> lines) {
        HostConfig config = new HostConfig();
        UnifiedSettings settings = config.settings();
        ScreenAdapter catalog = config.catalogAccess();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                loadFailures.incrementAndGet();
                continue;
            }
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            try {
                switch (key) {
                    case "schema" -> Integer.parseInt(value);
                    case "preset" -> config.setPreset(QualityPreset.valueOf(value));
                    case "renderer.enabled" -> settings.enabled = parseBoolean(value);
                    case "renderer.sight_visit_cap" ->
                            settings.sightVisitCap = Integer.parseInt(value);
                    case "renderer.resort_translucent" ->
                            settings.resortTranslucent = parseBoolean(value);
                    case "throttle.entity_ticks" ->
                            config.setThrottleEntityTicks(parseBoolean(value));
                    case "throttle.block_entity_ticks" ->
                            config.setThrottleBlockEntityTicks(parseBoolean(value));
                    case "throttle.skip_distant_entity_render" ->
                            config.setSkipDistantEntityRender(parseBoolean(value));
                    default -> {
                        if (key.startsWith("option.")
                                && applyOption(catalog, key.substring(7), value)) {
                            // mapped onto the schema
                        } else {
                            loadFailures.incrementAndGet();
                            config.unknownKeys().put(key, value);
                        }
                    }
                }
            } catch (RuntimeException badValue) {
                loadFailures.incrementAndGet();
                config.unknownKeys().put(key, value);
            }
        }
        config.sanitise();
        return config;
    }

    private static boolean applyOption(ScreenAdapter catalog, String id, String value) {
        OptionCatalog.Option option = OptionCatalog.byId(id);
        if (option == null) {
            return false;
        }
        switch (option.kind()) {
            case TOGGLE -> catalog.setToggle(id, parseBoolean(value));
            case STEPPED -> catalog.setStepped(id, Integer.parseInt(value));
            case CHOICE -> catalog.setChoice(id, Integer.parseInt(value));
        }
        return true;
    }

    private static boolean parseBoolean(String value) {
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException("not a boolean: " + value);
    }

    /** Atomic save via the one store. Returns false instead of throwing. */
    public boolean save(Path file, HostConfig config) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(config, "config");
        try {
            SettingsStore.save(file, config.settings());
            return true;
        } catch (IOException | RuntimeException e) {
            saveFailures.incrementAndGet();
            return false;
        }
    }
}
