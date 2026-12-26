/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

/**
 * Cheap, static signals gathered without loading or executing any mod code.
 * Counts come from archive entry names/sizes only.
 */
public record ModSignals(
        int entryCount,
        int classCount,
        int textureCount,
        long textureBytes,
        int modelCount,
        int soundCount,
        int dataFileCount,
        int mixinConfigCount,
        boolean hasAccessWidener) {

    public ModSignals {
        entryCount = Math.max(0, entryCount);
        classCount = Math.max(0, classCount);
        textureCount = Math.max(0, textureCount);
        textureBytes = Math.max(0, textureBytes);
        modelCount = Math.max(0, modelCount);
        soundCount = Math.max(0, soundCount);
        dataFileCount = Math.max(0, dataFileCount);
        mixinConfigCount = Math.max(0, mixinConfigCount);
    }

    public static ModSignals empty() {
        return new ModSignals(0, 0, 0, 0, 0, 0, 0, 0, false);
    }

    public boolean hasAny() {
        return entryCount > 0 || classCount > 0 || textureCount > 0 || mixinConfigCount > 0;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private int entryCount, classCount, textureCount, modelCount, soundCount, dataFileCount, mixinConfigCount;
        private long textureBytes;
        private boolean hasAccessWidener;
        public Builder entryCount(int v) { entryCount = v; return this; }
        public Builder classCount(int v) { classCount = v; return this; }
        public Builder textureCount(int v) { textureCount = v; return this; }
        public Builder textureBytes(long v) { textureBytes = v; return this; }
        public Builder modelCount(int v) { modelCount = v; return this; }
        public Builder soundCount(int v) { soundCount = v; return this; }
        public Builder dataFileCount(int v) { dataFileCount = v; return this; }
        public Builder mixinConfigCount(int v) { mixinConfigCount = v; return this; }
        public Builder hasAccessWidener(boolean v) { hasAccessWidener = v; return this; }
        public ModSignals build() {
            return new ModSignals(entryCount, classCount, textureCount, textureBytes,
                    modelCount, soundCount, dataFileCount, mixinConfigCount, hasAccessWidener);
        }
    }
}
