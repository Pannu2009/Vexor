package com.arzh.vexor.client.render.extras;

/**
 * Pure spawn-chunk keep-loaded decision. Default keeps loaded (vanilla).
 * Only an explicit opt-in (keepSpawnChunksLoaded=false, extras on)
 * allows unloading, and never while players are online in that world
 * unless the caller asserts it is safe via allowUnloadWithPlayers.
 */
public final class SpawnChunkPolicy {
    private SpawnChunkPolicy() { }
    public static boolean shouldKeepLoaded(ClientExtrasSettings settings,
                                           boolean isSpawnChunk,
                                           boolean playersOnline,
                                           boolean allowUnloadWithPlayers) {
        if (!isSpawnChunk) return false;
        if (!settings.extrasEnabled) return true;
        if (settings.keepSpawnChunksLoaded) return true;
        if (playersOnline && !allowUnloadWithPlayers) return true;
        return false;
    }
}
