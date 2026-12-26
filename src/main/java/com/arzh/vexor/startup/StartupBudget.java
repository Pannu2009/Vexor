package com.arzh.vexor.startup;
/** Startup time budget in abstract cost units (caller-defined, e.g. ms). */
public record StartupBudget(long units){
    public StartupBudget{ if(units<=0) throw new IllegalArgumentException("budget must be positive"); }
}
