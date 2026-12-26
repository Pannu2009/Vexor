package com.arzh.vexor.client.render.host;

import com.arzh.vexor.client.render.screen.OptionCatalog;
import com.arzh.vexor.client.render.screen.QualityPreset;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Persistence for {@link HostConfig}: own plain-text {@code key=value}
 * format with a version header. Unknown keys are preserved verbatim so a
 * newer build's settings survive a downgrade. Loading never throws:
 * missing/corrupt files yield defaults and bump a diagnostics counter
 * (fail-open; the game must start even with a broken config).
 */
public final class ConfigStore {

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
        HostConfig config = new HostConfig();
        List<String> lines;
        try {
            if (!Files.exists(file)) {
                return config;
            }
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            loadFailures.incrementAndGet();
            return config;
        }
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
                applyLine(config, key, value);
            } catch (RuntimeException badValue) {
                loadFailures.incrementAndGet();
                config.unknownKeys().put(key, value);
            }
        }
        config.sanitise();
        return config;
    }

    private void applyLine(HostConfig config, String key, String value) {
        switch (key) {
            case "schema" -> {
                // Version is informational on load; unknown future keys are
                // preserved below, known keys clamp in sanitise().
                Integer.parseInt(value);
            }
            case "preset" -> config.setPreset(QualityPreset.valueOf(value));
            case "renderer.enabled" ->
                    config.renderer().rendererEnabled = parseBoolean(value);
            case "renderer.sight_visit_cap" ->
                    config.renderer().sightVisitCap = Integer.parseInt(value);
            case "renderer.resort_translucent" ->
                    config.renderer().resortTranslucent = parseBoolean(value);
            case "throttle.entity_ticks" ->
                    config.setThrottleEntityTicks(parseBoolean(value));
            case "throttle.block_entity_ticks" ->
                    config.setThrottleBlockEntityTicks(parseBoolean(value));
            case "throttle.skip_distant_entity_render" ->
                    config.setSkipDistantEntityRender(parseBoolean(value));
            default -> {
                if (key.startsWith("option.")) {
                    applyOption(config, key.substring("option.".length()), value);
                } else {
                    config.unknownKeys().put(key, value);
                }
            }
        }
    }

    private void applyOption(HostConfig config, String id, String value) {
        OptionCatalog.Option option = OptionCatalog.byId(id);
        if (option == null) {
            config.unknownKeys().put("option." + id, value);
            return;
        }
        switch (option.kind()) {
            case TOGGLE -> config.putToggle(id, parseBoolean(value));
            case STEPPED -> config.putStepped(id, Integer.parseInt(value));
            case CHOICE -> config.putChoice(id, Integer.parseInt(value));
        }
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

    /** Atomic save (temp file + move). Returns false instead of throwing. */
    public boolean save(Path file, HostConfig config) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(config, "config");
        StringBuilder out = new StringBuilder();
        out.append(HEADER).append('\n');
        out.append("schema=").append(HostConfig.SCHEMA_VERSION).append('\n');
        out.append("preset=").append(config.preset().name()).append('\n');
        out.append("renderer.enabled=").append(config.renderer().rendererEnabled).append('\n');
        out.append("renderer.sight_visit_cap=").append(config.renderer().sightVisitCap).append('\n');
        out.append("renderer.resort_translucent=")
                .append(config.renderer().resortTranslucent).append('\n');
        out.append("throttle.entity_ticks=").append(config.throttleEntityTicks()).append('\n');
        out.append("throttle.block_entity_ticks=")
                .append(config.throttleBlockEntityTicks()).append('\n');
        out.append("throttle.skip_distant_entity_render=")
                .append(config.skipDistantEntityRender()).append('\n');
        for (OptionCatalog.Option option : OptionCatalog.all()) {
            out.append("option.").append(option.id()).append('=');
            switch (option.kind()) {
                case TOGGLE -> out.append(config.toggle(option.id()));
                case STEPPED -> out.append(config.steppedValue(option.id()));
                case CHOICE -> out.append(config.choice(option.id()));
            }
            out.append('\n');
        }
        for (Map.Entry<String, String> unknown : config.unknownKeys().entrySet()) {
            out.append(unknown.getKey()).append('=').append(unknown.getValue()).append('\n');
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(temp, out.toString(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            saveFailures.incrementAndGet();
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // Best effort; a stale .tmp is harmless.
            }
            return false;
        }
    }
}
