package com.arzh.vexor.dynamicfix.resources;

/** A resource pack holding cached lookups that can be dropped on reload. */
public interface ICachingResourcePack {
    void invalidateCache();
}
