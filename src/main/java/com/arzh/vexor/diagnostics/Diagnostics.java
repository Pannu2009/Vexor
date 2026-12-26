package com.arzh.vexor.diagnostics;

import com.arzh.vexor.config.EarlyConfig;
import com.arzh.vexor.core.ModuleRegistry;
import java.util.List;

/** Single diagnostics snapshot source. No personal data. Pure Java. */
public final class Diagnostics {
    public record Snapshot(String version, boolean safeMode, long configGeneration,
                           List<ModuleRegistry.ModuleStatus> modules) {
        public String summaryLine() {
            long ready = modules.stream().filter(m -> m.state() == ModuleRegistry.State.READY).count();
            return "VEXOR " + version + " modules ready " + ready + "/" + modules.size()
                    + " safeMode=" + safeMode + " configGen=" + configGeneration;
        }
    }
    public static Snapshot of(String version, EarlyConfig.Snapshot config, ModuleRegistry registry) {
        return new Snapshot(version, config.safeMode(), config.generation(), registry.statuses());
    }
    private Diagnostics() {}
}
