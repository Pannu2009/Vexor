package com.arzh.vexor.chronictick.world;

/**
 * Toggle set for the world / chunk / block / hopper lane.
 * Spec sections 4.1, 4.2, 6.1, 10: master switch plus per-area switches,
 * every default parity-safe, hopper switchable independently of other
 * block-entity work. Pure logic: no game types, so it can be unit tested
 * and later bound to a real config file by the integration layer.
 */
public final class WorldConfig {
    public boolean masterEnabled = true;
    public boolean worldEnabled = true;
    public boolean chunkEnabled = true;
    public boolean blockEnabled = true;
    public boolean hopperEnabled = true;
    public boolean shapesEnabled = true;

    /** Per-cache toggles (spec 4.2): a cache with any parity risk can be
     *  switched off without losing the rest of the chunk lane. */
    public boolean chunkLastAccessCache = true;
    public boolean neighbourLookupCache = true;
    public boolean shapeQueryCache = true;
    public boolean sectionCounters = true;

    public boolean worldActive()  { return masterEnabled && worldEnabled; }
    public boolean chunkActive()  { return masterEnabled && chunkEnabled; }
    public boolean blockActive()  { return masterEnabled && blockEnabled; }
    /** Hopper needs both the block lane and its own switch (spec 6.1). */
    public boolean hopperActive() { return blockActive() && hopperEnabled; }
    public boolean shapesActive() { return masterEnabled && shapesEnabled; }

    public boolean chunkCacheActive() {
        return chunkActive() && chunkLastAccessCache;
    }
    public boolean neighbourCacheActive() {
        return blockActive() && neighbourLookupCache;
    }
    public boolean shapeCacheActive() {
        return shapesActive() && shapeQueryCache;
    }
    public boolean sectionCountersActive() {
        return chunkActive() && sectionCounters;
    }

    /** Master off restores every vanilla path (spec 4.1, 10). */
    public void disableAll() { masterEnabled = false; }

    public WorldConfig copy() {
        WorldConfig c = new WorldConfig();
        c.masterEnabled = masterEnabled;
        c.worldEnabled = worldEnabled;
        c.chunkEnabled = chunkEnabled;
        c.blockEnabled = blockEnabled;
        c.hopperEnabled = hopperEnabled;
        c.shapesEnabled = shapesEnabled;
        c.chunkLastAccessCache = chunkLastAccessCache;
        c.neighbourLookupCache = neighbourLookupCache;
        c.shapeQueryCache = shapeQueryCache;
        c.sectionCounters = sectionCounters;
        return c;
    }
}
