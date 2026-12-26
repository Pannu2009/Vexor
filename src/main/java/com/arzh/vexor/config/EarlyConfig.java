package com.arzh.vexor.config;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/** Early config: safe defaults on missing/corrupt file. Pure Java. */
public final class EarlyConfig {
    public record Snapshot(boolean safeMode, boolean verbose, Set<String> killedModules, long generation) {
        public Snapshot { killedModules = Set.copyOf(killedModules); }
        public static Snapshot defaults(long generation) {
            return new Snapshot(false, false, Set.of(), generation);
        }
    }

    public enum GateReason { ENABLED, SAFE_MODE, EARLY_KILL, CONFIG_OFF, DEFAULT_OFF }

    /** Precedence: safe mode > early kill > config value > default. */
    public static GateReason gate(Snapshot snap, String moduleId, Boolean configValue, boolean defaultOn) {
        if (snap.safeMode()) return GateReason.SAFE_MODE;
        if (snap.killedModules().contains(moduleId)) return GateReason.EARLY_KILL;
        if (configValue != null) return configValue ? GateReason.ENABLED : GateReason.CONFIG_OFF;
        return defaultOn ? GateReason.ENABLED : GateReason.DEFAULT_OFF;
    }

    public static Snapshot load(Path file, long generation) {
        try {
            if (!Files.isRegularFile(file)) return Snapshot.defaults(generation);
            try (Reader r = Files.newBufferedReader(file)) { return parse(r, generation); }
        } catch (IOException | RuntimeException e) {
            return Snapshot.defaults(generation);
        }
    }

    public static Snapshot parse(String text, long generation) {
        try { return parse(new StringReader(text), generation); }
        catch (IOException e) { return Snapshot.defaults(generation); }
    }

    private static Snapshot parse(Reader reader, long generation) throws IOException {
        Properties p = new Properties();
        p.load(reader);
        boolean safe = Boolean.parseBoolean(p.getProperty("safe_mode", "false").trim());
        boolean verbose = Boolean.parseBoolean(p.getProperty("verbose", "false").trim());
        Set<String> killed = new HashSet<>();
        String kill = p.getProperty("kill_modules", "");
        for (String part : kill.split(",")) {
            String id = part.trim();
            if (!id.isEmpty()) killed.add(id);
        }
        return new Snapshot(safe, verbose, killed, generation);
    }
}
