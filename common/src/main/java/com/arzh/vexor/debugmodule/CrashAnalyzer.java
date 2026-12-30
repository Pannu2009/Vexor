package com.arzh.vexor.debugmodule;

import java.util.ArrayList;
import java.util.List;

/** Decides whether a crash is Vexor's own fault and which module owns it. */
public final class CrashAnalyzer {
    private CrashAnalyzer() {}

    public record Verdict(boolean vexorCaused, String module, String firstVexorFrame, String rootCause) {}

    private static final String[][] MODULE_PREFIXES = {
        {"com.arzh.vexor.debugmodule.", "DebugModule"},
        {"com.arzh.vexor.dynamicfix.", "DynamicFix"},
        {"com.arzh.vexor.memoryfix.", "MemoryFix"},
        {"com.arzh.vexor.cullforge.", "CullForge"},
        {"com.arzh.vexor.swiftdraw.", "SwiftDraw"},
        {"com.arzh.vexor.chronicextra.", "ChronicExtra"},
        {"com.arzh.vexor.chronicx.", "ChronicX"},
        {"com.arzh.vexor.chronictick.", "ChronicTick"},
        
        
        {"com.arzh.vexor.mixin.", "Mixin core"},
        {"com.arzh.vexor.leakseal.", "LeakSeal"},
        {"com.arzh.vexor.quickcraft.", "QuickCraft"},
        {"com.arzh.vexor.orbmerge.", "OrbMerge"},
        {"com.arzh.vexor.taskflow.", "TaskFlow"},
        {"com.arzh.vexor.lightforge.", "LightForge"},
        {"com.arzh.vexor.trimkit.", "TrimKit"},
        {"com.arzh.vexor.terrainforge.", "TerrainForge"},
        {"com.arzh.vexor.ticktrim.", "TickTrim"},
        {"com.arzh.vexor.mindtrim.", "MindTrim"},
        {"com.arzh.vexor.overlay.", "Overlay"},
        {"com.arzh.vexor.neoforge.", "Vexor entrypoint"},
        {"com.arzh.vexor.", "Vexor (unclassified)"},
    };

    public static Verdict analyze(Throwable throwable) {
        if (throwable == null) return new Verdict(false, "none", "none", "none");
        Throwable root = throwable;
        List<Throwable> chain = new ArrayList<>();
        while (root != null && !chain.contains(root)) {
            chain.add(root);
            if (root.getCause() == null || root.getCause() == root) break;
            root = root.getCause();
        }
        // Deepest cause first: that is where the fault actually started.
        for (int i = chain.size() - 1; i >= 0; i--) {
            for (StackTraceElement frame : chain.get(i).getStackTrace()) {
                if (frame.getClassName().startsWith("com.arzh.vexor.debugmodule.")) continue;
                String module = moduleFor(frame.getClassName());
                if (module != null) {
                    return new Verdict(true, module, frame.toString(),
                            root.getClass().getName() + ": " + String.valueOf(root.getMessage()));
                }
            }
        }
        return new Verdict(false, "not Vexor", "none",
                root.getClass().getName() + ": " + String.valueOf(root.getMessage()));
    }

    public static String moduleFor(String className) {
        if (className == null) return null;
        for (String[] pair : MODULE_PREFIXES) {
            if (className.startsWith(pair[0])) return pair[1];
        }
        return null;
    }
}
