package com.arzh.vexor.debugmodule;

public final class ModuleRecord {
    private final String name;
    private volatile ModuleStatus status = ModuleStatus.PENDING;
    private volatile long startedAtMillis;
    private volatile long finishedAtMillis;
    private volatile String failure;

    ModuleRecord(String name) { this.name = name; }
    public String name() { return name; }
    public ModuleStatus status() { return status; }
    public long loadMillis() {
        return finishedAtMillis == 0 ? -1 : Math.max(0, finishedAtMillis - startedAtMillis);
    }
    public String failure() { return failure; }
    void loading() { status = ModuleStatus.LOADING; startedAtMillis = System.currentTimeMillis(); }
    void loaded() { status = ModuleStatus.LOADED; finishedAtMillis = System.currentTimeMillis(); }
    void failed(Throwable t) {
        status = ModuleStatus.FAILED;
        finishedAtMillis = System.currentTimeMillis();
        failure = t == null ? "unknown" : t.getClass().getName() + ": " + String.valueOf(t.getMessage());
    }
    void skipped(String reason) { status = ModuleStatus.SKIPPED; failure = reason; finishedAtMillis = System.currentTimeMillis(); }
    @Override public String toString() {
        return name + " = " + status + (loadMillis() >= 0 ? " (" + loadMillis() + " ms)" : "")
                + (failure == null ? "" : " [" + failure + "]");
    }
}
