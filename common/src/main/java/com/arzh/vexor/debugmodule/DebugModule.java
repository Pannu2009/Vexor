package com.arzh.vexor.debugmodule;

import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full DebugModule for Vexor.
 *
 * Records the whole jar log: every module load line, every DebugModule
 * log call, captured System.out/System.err, uncaught exceptions on any
 * thread, and a crash dump naming whether Vexor itself caused the crash
 * and which module owns the first Vexor frame.
 *
 * Files (relative to the game directory):
 *   logs/vexor-debug.log          - full session log, appended live
 *   logs/vexor-crash-<time>.log   - crash dump with verdict + full log tail
 */
public final class DebugModule {
    private DebugModule() {}

    public static final String[] KNOWN_MODULES = {
        "DebugModule", "ChronicX", "ChronicBrain", "ChronicTick",
        "DynamicFix", "MemoryFix", "CullForge", "SwiftDraw", "LeakSeal",
        "QuickCraft", "OrbMerge",
        "TerrainForge", "TickTrim", "MindTrim", "Overlay"
    };

    private static final int RING_CAPACITY = 20000;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Map<String, ModuleRecord> MODULES =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private static final Deque<String> RING = new ArrayDeque<>();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final AtomicBoolean CRASH_DUMPED = new AtomicBoolean(false);

    private static Path logFile;
    private static PrintStream originalOut;
    private static PrintStream originalErr;
    private static Thread.UncaughtExceptionHandler previousHandler;
    private static String vexorVersion = "unknown";
    private static long bootMillis;

    public static synchronized void init(String version) {
        if (!INITIALIZED.compareAndSet(false, true)) return;
        vexorVersion = version == null ? "unknown" : version;
        bootMillis = System.currentTimeMillis();
        for (String name : KNOWN_MODULES) MODULES.put(name, new ModuleRecord(name));
        try {
            Path logs = Path.of("logs");
            Files.createDirectories(logs);
            logFile = logs.resolve("vexor-debug.log");
        } catch (Throwable t) {
            logFile = null;
        }
        installCrashHandler();
        captureStreams();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log("INFO", "DebugModule", "Shutdown hook: session ending, uptime "
                    + (System.currentTimeMillis() - bootMillis) + " ms");
            logModuleSummary();
        }, "vexor-debug-shutdown"));
        log("INFO", "DebugModule", "DebugModule loaded, Vexor " + vexorVersion
                + ", java " + System.getProperty("java.version")
                + ", os " + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                + ", maxHeapMB " + (Runtime.getRuntime().maxMemory() / (1024 * 1024)));
        moduleLoaded("DebugModule");
    }

    // ---- module loading -------------------------------------------------

    @FunctionalInterface
    public interface ModuleInit { void run() throws Throwable; }

    /** Runs a module init, records "Module X loaded" or the failure, rethrows on failure. */
    public static void loadModule(String name, ModuleInit init) {
        ModuleRecord record = record(name);
        record.loading();
        log("INFO", "DebugModule", "Module " + name + " loading...");
        try {
            init.run();
            record.loaded();
            log("INFO", "DebugModule", "Module " + name + " loaded (" + record.loadMillis() + " ms)");
        } catch (Throwable t) {
            record.failed(t);
            log("ERROR", "DebugModule", "Module " + name + " FAILED to load");
            recordThrowable("module load: " + name, t);
            if (t instanceof RuntimeException re) throw re;
            if (t instanceof Error err) throw err;
            throw new RuntimeException("Module " + name + " failed to load", t);
        }
    }

    public static void moduleLoaded(String name) {
        ModuleRecord record = record(name);
        if (record.status() == ModuleStatus.PENDING) record.loading();
        record.loaded();
        log("INFO", "DebugModule", "Module " + name + " loaded (" + record.loadMillis() + " ms)");
    }

    public static void moduleSkipped(String name, String reason) {
        record(name).skipped(reason);
        log("WARN", "DebugModule", "Module " + name + " skipped: " + reason);
    }

    public static List<ModuleRecord> modules() {
        synchronized (MODULES) { return new ArrayList<>(MODULES.values()); }
    }

    public static void logModuleSummary() {
        log("INFO", "DebugModule", "Module summary:");
        for (ModuleRecord record : modules()) log("INFO", "DebugModule", "  " + record);
    }

    private static ModuleRecord record(String name) {
        synchronized (MODULES) {
            return MODULES.computeIfAbsent(name, ModuleRecord::new);
        }
    }

    // ---- logging ---------------------------------------------------------

    public static void info(String module, String message) { log("INFO", module, message); }
    public static void warn(String module, String message) { log("WARN", module, message); }
    public static void error(String module, String message) { log("ERROR", module, message); }

    public static synchronized void log(String level, String module, String message) {
        String line = "[" + LocalDateTime.now().format(TS) + "] [" + level + "] ["
                + Thread.currentThread().getName() + "] [" + module + "] " + message;
        synchronized (RING) {
            RING.addLast(line);
            while (RING.size() > RING_CAPACITY) RING.removeFirst();
        }
        appendToFile(line);
        PrintStream out = originalOut != null ? originalOut : System.out;
        out.println("[Vexor/" + module + "] " + message);
    }

    public static void recordThrowable(String context, Throwable throwable) {
        if (throwable == null) return;
        CrashAnalyzer.Verdict verdict = CrashAnalyzer.analyze(throwable);
        log("ERROR", "DebugModule", "Throwable in " + context + ": " + throwable);
        log("ERROR", "DebugModule", "Crash verdict: vexorCaused=" + verdict.vexorCaused()
                + ", module=" + verdict.module()
                + ", firstVexorFrame=" + verdict.firstVexorFrame()
                + ", rootCause=" + verdict.rootCause());
        StringWriter sw = new StringWriter();
        throwable.printStackTrace(new PrintWriter(sw));
        for (String line : sw.toString().split("\\R")) {
            synchronized (RING) {
                RING.addLast(line);
                while (RING.size() > RING_CAPACITY) RING.removeFirst();
            }
            appendToFile(line);
        }
    }

    // ---- crash handling ----------------------------------------------------

    private static void installCrashHandler() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                recordThrowable("uncaught on thread " + thread.getName(), throwable);
                dumpCrash(thread, throwable);
            } catch (Throwable ignored) {
                // Never mask the original crash.
            } finally {
                if (previousHandler != null) {
                    previousHandler.uncaughtException(thread, throwable);
                } else {
                    PrintStream err = originalErr != null ? originalErr : System.err;
                    err.println("Exception in thread \"" + thread.getName() + "\" " + throwable);
                    throwable.printStackTrace(err);
                }
            }
        });
    }

    public static Path dumpCrash(Thread thread, Throwable throwable) {
        if (!CRASH_DUMPED.compareAndSet(false, true)) return null;
        CrashAnalyzer.Verdict verdict = CrashAnalyzer.analyze(throwable);
        StringBuilder sb = new StringBuilder();
        sb.append("=== Vexor crash dump ===\n");
        sb.append("Time: ").append(LocalDateTime.now().format(TS)).append('\n');
        sb.append("Vexor version: ").append(vexorVersion).append('\n');
        sb.append("Thread: ").append(thread == null ? "unknown" : thread.getName()).append('\n');
        sb.append("Uptime ms: ").append(System.currentTimeMillis() - bootMillis).append('\n');
        sb.append("Java: ").append(System.getProperty("java.version"))
          .append("  OS: ").append(System.getProperty("os.name"))
          .append(' ').append(System.getProperty("os.arch")).append('\n');
        sb.append("Max heap MB: ").append(Runtime.getRuntime().maxMemory() / (1024 * 1024))
          .append("  Used MB: ")
          .append((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024))
          .append('\n');
        sb.append("\n--- Verdict ---\n");
        sb.append("Caused by Vexor itself: ").append(verdict.vexorCaused() ? "YES" : "NO").append('\n');
        sb.append("Owning module: ").append(verdict.module()).append('\n');
        sb.append("First Vexor frame: ").append(verdict.firstVexorFrame()).append('\n');
        sb.append("Root cause: ").append(verdict.rootCause()).append('\n');
        sb.append("\n--- Module states ---\n");
        for (ModuleRecord record : modules()) sb.append(record).append('\n');
        sb.append("\n--- Full stack trace ---\n");
        StringWriter sw = new StringWriter();
        if (throwable != null) throwable.printStackTrace(new PrintWriter(sw));
        sb.append(sw);
        sb.append("\n--- Whole jar log (session, last ").append(RING_CAPACITY).append(" lines) ---\n");
        synchronized (RING) {
            for (String line : RING) sb.append(line).append('\n');
        }
        try {
            Path logs = Path.of("logs");
            Files.createDirectories(logs);
            Path dump = logs.resolve("vexor-crash-" + LocalDateTime.now().format(FILE_TS) + ".log");
            Files.writeString(dump, sb.toString(), StandardCharsets.UTF_8);
            appendToFile("Crash dump written to " + dump.toAbsolutePath());
            return dump;
        } catch (IOException e) {
            appendToFile("Crash dump FAILED: " + e);
            return null;
        }
    }

    // ---- stream capture -----------------------------------------------------

    private static void captureStreams() {
        originalOut = System.out;
        originalErr = System.err;
        System.setOut(new PrintStream(new TeeOutputStream(originalOut, "STDOUT"), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new TeeOutputStream(originalErr, "STDERR"), true, StandardCharsets.UTF_8));
    }

    private static final class TeeOutputStream extends java.io.OutputStream {
        private final PrintStream target;
        private final String tag;
        private final StringBuilder buffer = new StringBuilder();

        TeeOutputStream(PrintStream target, String tag) { this.target = target; this.tag = tag; }

        @Override public synchronized void write(int b) {
            target.write(b);
            if (b == '\n') flushLine();
            else if (b != '\r') buffer.append((char) b);
        }

        @Override public synchronized void write(byte[] bytes, int off, int len) {
            target.write(bytes, off, len);
            String text = new String(bytes, off, len, StandardCharsets.UTF_8);
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') flushLine();
                else if (c != '\r') buffer.append(c);
            }
        }

        @Override public synchronized void flush() { target.flush(); }

        private void flushLine() {
            String line = buffer.toString();
            buffer.setLength(0);
            // Skip DebugModule's own console echo to avoid double-recording.
            if (line.startsWith("[Vexor/")) return;
            String stamped = "[" + LocalDateTime.now().format(TS) + "] [" + tag + "] " + line;
            synchronized (RING) {
                RING.addLast(stamped);
                while (RING.size() > RING_CAPACITY) RING.removeFirst();
            }
            appendToFile(stamped);
        }
    }

    private static void appendToFile(String line) {
        if (logFile == null) return;
        try {
            Files.writeString(logFile, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
            // Logging must never crash the game.
        }
    }

    public static List<String> logTail(int maxLines) {
        synchronized (RING) {
            List<String> all = new ArrayList<>(RING);
            int from = Math.max(0, all.size() - maxLines);
            return all.subList(from, all.size());
        }
    }
}
