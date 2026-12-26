package com.arzh.vexor.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Explicit module registry. No scanning, no reflection, no ServiceLoader. Pure Java. */
public final class ModuleRegistry {
    public enum Side { CLIENT, SERVER, BOTH }
    public enum State { REGISTERED, READY, DISABLED, FAILED, SHUTDOWN }
    public enum Health { OK, DEGRADED, DISABLED, FAILED, UNKNOWN }

    public interface VexorModule {
        String id();
        Side side();
        default List<String> dependencies() { return List.of(); }
        default boolean core() { return false; }
        void init() throws Exception;
        default void shutdown() {}
    }

    public record ModuleStatus(String id, State state, Health health, String reason) {}

    private final Map<String, VexorModule> modules = new LinkedHashMap<>();
    private final Map<String, ModuleStatus> statuses = new LinkedHashMap<>();

    public void register(VexorModule module) {
        Objects.requireNonNull(module);
        String id = Objects.requireNonNull(module.id());
        if (modules.putIfAbsent(id, module) != null) {
            throw new IllegalStateException("duplicate module id: " + id);
        }
        statuses.put(id, new ModuleStatus(id, State.REGISTERED, Health.UNKNOWN, ""));
    }

    /** Init in registration order. Core failure is loud; non-core failure is isolated. */
    public void initAll(Side physicalSide, java.util.Set<String> killedIds) {
        java.util.Map<String, String> reasons = new java.util.HashMap<>();
        for (String id : killedIds) reasons.put(id, "killed by early config");
        initAll(physicalSide, reasons);
    }

    /**
     * Init with an explicit disabled-reason per module id, so registry
     * reporting says WHY a module is off (safe mode vs early kill vs
     * compat overlap) instead of one generic label for all three.
     */
    public void initAll(Side physicalSide, java.util.Map<String, String> disabledReasons) {
        java.util.Set<String> killedIds = disabledReasons.keySet();
        for (VexorModule m : modules.values()) {
            if (m.side() != Side.BOTH && m.side() != physicalSide) {
                set(m.id(), State.DISABLED, Health.DISABLED, "wrong side");
                continue;
            }
            if (killedIds.contains(m.id()) && !m.core()) {
                set(m.id(), State.DISABLED, Health.DISABLED, disabledReasons.get(m.id()));
                continue;
            }
            for (String dep : m.dependencies()) {
                ModuleStatus d = statuses.get(dep);
                if (d == null || d.state() != State.READY) {
                    set(m.id(), State.FAILED, Health.FAILED, "dependency not ready: " + dep);
                    break;
                }
            }
            if (statuses.get(m.id()).state() == State.FAILED) continue;
            try {
                m.init();
                set(m.id(), State.READY, Health.OK, "");
            } catch (Exception e) {
                if (m.core()) throw new IllegalStateException("core module failed: " + m.id(), e);
                set(m.id(), State.FAILED, Health.FAILED, e.getClass().getSimpleName());
            }
        }
    }

    public void shutdownAll() {
        List<VexorModule> reverse = new ArrayList<>(modules.values());
        java.util.Collections.reverse(reverse);
        for (VexorModule m : reverse) {
            if (statuses.get(m.id()).state() == State.READY) {
                try { m.shutdown(); } catch (RuntimeException ignored) { /* shutdown never throws */ }
                set(m.id(), State.SHUTDOWN, Health.UNKNOWN, "");
            }
        }
    }

    public List<ModuleStatus> statuses() { return List.copyOf(statuses.values()); }
    public ModuleStatus status(String id) { return statuses.get(id); }
    private void set(String id, State s, Health h, String r) { statuses.put(id, new ModuleStatus(id, s, h, r)); }
}
