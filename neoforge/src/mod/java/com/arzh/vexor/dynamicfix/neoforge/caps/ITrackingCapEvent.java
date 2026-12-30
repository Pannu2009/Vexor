package com.arzh.vexor.dynamicfix.neoforge.caps;

import net.neoforged.neoforge.capabilities.BaseCapability;

import java.util.Set;

/** Capability-registration events that record which capabilities they saw. */
public interface ITrackingCapEvent {
    Set<BaseCapability<?, ?>> dynamicfix$getTrackedCaps();
}
