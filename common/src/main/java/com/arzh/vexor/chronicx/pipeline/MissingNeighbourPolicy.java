package com.arzh.vexor.chronicx.pipeline;
/** What extraction does when a shell neighbour section is not loaded (spec 3.4). */
public enum MissingNeighbourPolicy{
 /** Refuse to snapshot; host retries when the neighbour arrives. No border holes, later fill-in. */
 REQUIRE_SHELL,
 /** Snapshot with air/daylight shell; host must re-mesh when the neighbour arrives. Fills sooner. */
 SAFE_FALLBACK
}
