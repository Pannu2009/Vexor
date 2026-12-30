package com.arzh.vexor.swiftdraw.injection.interfaces;

import com.arzh.vexor.swiftdraw.feature.map_atlas_generation.MapAtlasTexture;

/** Extra state the map atlas feature hangs off the vanilla map renderer. */
public interface MapRenderAccess {

    /** Atlas texture registered under the given atlas id, or null. */
    MapAtlasTexture swiftdraw$getMapAtlasTexture(int atlasId);

    /** Packed atlas slot for a map id, or -1 when the map has no slot. */
    int swiftdraw$getAtlasMapping(int mapId);
}
