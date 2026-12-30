package com.arzh.vexor.mixinconfig;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Audits the 25 hand-maintained mixin configs as data. No Minecraft runtime,
 * no classloading of mixin classes (static init / client-class resolution).
 * Logic mirrored in Python against the 26.27 tree before writing this:
 * 421 entries, 0 duplicates, all resolve (incl. $Inner), toml == files.
 */
@Timeout(60)
class MixinConfigTest {

    private static final Path ROOT = Path.of(System.getProperty("vexor.projectDir", "."));
    private static final List<Path> RESOURCE_DIRS = List.of(
            ROOT.resolve("common/src/main/resources"),
            ROOT.resolve("neoforge/src/mod/resources"));
    private static final List<Path> JAVA_DIRS = List.of(
            ROOT.resolve("common/src/main/java"),
            ROOT.resolve("neoforge/src/mod/java"));
    private static final List<String> SIDES = List.of("mixins", "client", "server");

    // Known, deliberate exceptions. Anything new must be added here consciously.
    private static final Set<String> EMPTY_OK = Set.of("vexor-chronictick.mixins.json"); // plugin-only, tick unwired
    private static final Set<String> OPTIONAL_OK = Set.of("vexor-leakseal.mixins.json"); // required:false, defaultRequire:0
    private static final Set<String> NO_MIN_VERSION_OK = Set.of();
    // TODO(Lane3 finding): ForgeHooksClientMixin sits in "mixins" (common) in
    // vexor-fixes but targets net.neoforged.neoforge.client.ClientHooks and
    // imports net.minecraft.client.*. Move it to "client" and delete this.
    private static final Set<String> SIDE_SPLIT_OK = Set.of(
            "com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources.ForgeHooksClientMixin");
    // Outer holder whose @Mixin classes are its static inners ($DoubleMixin...).
    private static final Set<String> ORPHAN_OK = Set.of();

    private record Entry(String config, String side, String fqcn) {}

    private static Map<String, JsonObject> configs() throws Exception {
        Map<String, JsonObject> out = new HashMap<>();
        for (Path dir : RESOURCE_DIRS) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.filter(p -> p.getFileName().toString().contains(".mixin")).toList()) {
                    String name = p.getFileName().toString();
                    if (!name.endsWith(".json")) continue;
                    JsonObject json = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                    assertTrue(out.put(name, json) == null, "duplicate config filename: " + name);
                }
            }
        }
        return out;
    }

    private static List<Entry> entries(Map<String, JsonObject> configs) {
        List<Entry> out = new ArrayList<>();
        configs.forEach((name, json) -> {
            String pkg = json.get("package").getAsString();
            for (String side : SIDES) {
                JsonArray arr = json.getAsJsonArray(side);
                if (arr == null) continue;
                arr.forEach(e -> out.add(new Entry(name, side, pkg + "." + e.getAsString())));
            }
        });
        return out;
    }

    private static boolean classFileExists(String fqcn) {
        String rel = fqcn.replace('.', '/') + ".class"; // $Inner stays literal: correct
        for (String dir : System.getProperty("vexor.mainClassesDirs", "").split(File.pathSeparator)) {
            if (!dir.isBlank() && Files.exists(Path.of(dir, rel))) return true;
        }
        return false;
    }

    private static Path sourceOf(String fqcn) {
        String rel = fqcn.split("\\$")[0].replace('.', '/') + ".java";
        for (Path dir : JAVA_DIRS) {
            Path p = dir.resolve(rel);
            if (Files.exists(p)) return p;
        }
        return null;
    }

    @Test
    void tomlListsExactlyTheConfigsOnDisk() throws Exception {
        String toml = Files.readString(
                ROOT.resolve("neoforge/src/mod/resources/META-INF/neoforge.mods.toml"));
        Set<String> listed = new HashSet<>();
        Matcher m = Pattern.compile("\\[\\[mixins]]\\s*\\nconfig\\s*=\\s*\"([^\"]+)\"").matcher(toml);
        while (m.find()) assertTrue(listed.add(m.group(1)), "config listed twice in toml: " + m.group(1));
        assertTrue(listed.equals(configs().keySet()),
                "toml vs disk mismatch: listed-only=" + diff(listed, configs().keySet())
                        + " disk-only=" + diff(configs().keySet(), listed));
    }

    @Test
    void everyEntryResolvesAndNoneIsDuplicated() throws Exception {
        Set<String> seen = new HashSet<>();
        for (Entry e : entries(configs())) {
            assertTrue(seen.add(e.fqcn()), "duplicate mixin entry: " + e.fqcn() + " in " + e.config());
            assertTrue(classFileExists(e.fqcn()),
                    "entry does not resolve to a compiled class: " + e.fqcn() + " (" + e.config() + ")");
        }
    }

    @Test
    void configPolicyAndPlugins() throws Exception {
        for (var c : configs().entrySet()) {
            JsonObject j = c.getValue();
            assertTrue(j.has("package"), c.getKey() + ": no package");
            assertTrue("JAVA_21".equals(j.get("compatibilityLevel").getAsString()),
                    c.getKey() + ": compatibilityLevel != JAVA_21");
            if (!NO_MIN_VERSION_OK.contains(c.getKey()))
                assertTrue(j.has("minVersion"), c.getKey() + ": no minVersion");
            int total = SIDES.stream().mapToInt(s -> j.has(s) ? j.getAsJsonArray(s).size() : 0).sum();
            if (total == 0)
                assertTrue(EMPTY_OK.contains(c.getKey()), c.getKey() + ": empty config (wiped by accident?)");
            if (!OPTIONAL_OK.contains(c.getKey())) {
                assertTrue(j.get("required").getAsBoolean(), c.getKey() + ": required != true");
                assertTrue(j.getAsJsonObject("injectors").get("defaultRequire").getAsInt() == 1,
                        c.getKey() + ": defaultRequire != 1 (silent no-apply on target drift)");
            }
            if (j.has("refmap")) fail(c.getKey() + ": refmap present; NeoForge Mojang-mapped build needs none, "
                    + "and the file would have to exist in the jar");
            if (j.has("plugin")) {
                String plugin = j.get("plugin").getAsString();
                assertTrue(classFileExists(plugin), c.getKey() + ": plugin does not resolve: " + plugin);
                // Source-level check only; instantiating would need sponge-mixin+ASM
                // on the test runtime and would run plugin static init.
                String src = Files.readString(sourceOf(plugin));
                assertTrue(src.contains("implements IMixinConfigPlugin")
                                || src.contains("extends MemoryFixMixinConfig"),
                        c.getKey() + ": plugin does not implement IMixinConfigPlugin: " + plugin);
            }
        }
    }

    @Test
    void commonSideMixinsDoNotTouchClientClasses() throws Exception {
        for (Entry e : entries(configs())) {
            if (!e.side().equals("mixins") || SIDE_SPLIT_OK.contains(e.fqcn())) continue;
            Path src = sourceOf(e.fqcn());
            assertTrue(src != null, "no source for " + e.fqcn());
            String text = Files.readString(src);
            assertTrue(!Pattern.compile("import\\s+(net\\.minecraft\\.client|net\\.neoforged\\.neoforge\\.client)\\.")
                            .matcher(text).find(),
                    e.fqcn() + " is in \"mixins\" (common) in " + e.config()
                            + " but imports client classes; move it to \"client\"");
        }
    }

    @Test
    void noOrphanMixinClasses() throws Exception {
        Set<String> listed = new HashSet<>();
        entries(configs()).forEach(e -> listed.add(e.fqcn()));
        List<String> orphans = new ArrayList<>();
        for (Path dir : JAVA_DIRS) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.walk(dir)) {
                for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String text = Files.readString(p);
                    if (!text.contains("@Mixin")) continue;
                    String fqcn = dir.relativize(p).toString()
                            .replace(File.separatorChar, '.').replaceAll("\\.java$", "");
                    boolean covered = listed.contains(fqcn)
                            || listed.stream().anyMatch(l -> l.startsWith(fqcn + "$"));
                    if (!covered && !ORPHAN_OK.contains(fqcn)) orphans.add(fqcn);
                }
            }
        }
        assertTrue(orphans.isEmpty(), "@Mixin classes in no config (forgot to register?): " + orphans);
    }

    private static Set<String> diff(Set<String> a, Set<String> b) {
        Set<String> d = new HashSet<>(a);
        d.removeAll(b);
        return d;
    }
}
