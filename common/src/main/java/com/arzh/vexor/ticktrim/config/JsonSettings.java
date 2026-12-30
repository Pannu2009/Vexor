package com.arzh.vexor.ticktrim.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Base class for a Gson-backed JSON settings file living in ./config/.
 * Subclasses expose their settings as public fields; they are serialized
 * as-is, pretty-printed.
 */
public abstract class JsonSettings {

    protected static final Logger LOGGER = LogManager.getLogger();

    /** Schema version of the file on disk; stamped on every save. */
    public int version = 0;

    /** Base name of the config file, without directory or extension. */
    public final String name;

    protected JsonSettings(String name) {
        this.name = name;
    }

    /** Version this build expects. A file with any other version is reset. */
    int expectedVersion() {
        return 1;
    }

    public static File fileFor(String name) {
        return new File("./config/" + name + ".json");
    }

    private static Gson gson() {
        return new GsonBuilder().setPrettyPrinting().create();
    }

    public void save() {
        version = expectedVersion();
        try (Writer writer = Files.newBufferedWriter(fileFor(name).toPath(), StandardCharsets.UTF_8)) {
            gson().toJson(this, writer);
        } catch (Exception e) {
            LOGGER.error(e);
        }
    }

    /**
     * Loads settings from disk, falling back to {@code defaults} when the
     * file is missing, unreadable, or from another schema version. A
     * missing or outdated file is (re)written with the values in use; an
     * unparseable file is left alone so the user can inspect it.
     */
    public static <T extends JsonSettings> T loadOrCreate(T defaults, Class<T> type) {
        File file = fileFor(defaults.name);
        if (!file.exists()) {
            defaults.save();
            return defaults;
        }
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            T loaded = gson().fromJson(reader, type);
            if (loaded == null) {
                throw new IllegalStateException("Empty config file");
            }
            if (loaded.version != loaded.expectedVersion()) {
                defaults.save();
                return defaults;
            }
            loaded.save();
            return loaded;
        } catch (Exception e) {
            LOGGER.error("Failed to load config for '{}'! Default config is used for now. Delete the file to reset.", defaults.name);
            LOGGER.error(e);
            return defaults;
        }
    }
}
