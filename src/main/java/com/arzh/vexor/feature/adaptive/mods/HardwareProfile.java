/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.adaptive.mods;

/** Rough machine capability, supplied by the integration layer. No probing happens here. */
public record HardwareProfile(int ramGb, int cpuCores, GpuTier gpuTier, int displayWidth, int displayHeight) {

    public enum GpuTier { LOW, MEDIUM, HIGH, ULTRA }

    public HardwareProfile {
        ramGb = Math.max(1, Math.min(256, ramGb));
        cpuCores = Math.max(1, Math.min(128, cpuCores));
        gpuTier = gpuTier == null ? GpuTier.MEDIUM : gpuTier;
        displayWidth = Math.max(640, displayWidth);
        displayHeight = Math.max(480, displayHeight);
    }

    /** 0..100 capability score. Deliberately coarse; presets only need brackets. */
    public int score() {
        int gpu = switch (gpuTier) { case LOW -> 8; case MEDIUM -> 22; case HIGH -> 36; case ULTRA -> 45; };
        int ram = ramGb >= 32 ? 25 : ramGb >= 16 ? 20 : ramGb >= 8 ? 12 : 5;
        int cpu = cpuCores >= 12 ? 20 : cpuCores >= 8 ? 16 : cpuCores >= 4 ? 10 : 4;
        long pixels = (long) displayWidth * displayHeight;
        int resPenalty = pixels > 3_700_000 ? 10 : pixels > 2_100_000 ? 5 : 0; // >1440p, >1080p
        return Math.max(0, Math.min(100, gpu + ram + cpu - resPenalty));
    }

    public static HardwareProfile lowEnd()  { return new HardwareProfile(8, 4, GpuTier.LOW, 1920, 1080); }
    public static HardwareProfile mid()     { return new HardwareProfile(16, 8, GpuTier.MEDIUM, 1920, 1080); }
    public static HardwareProfile highEnd() { return new HardwareProfile(32, 12, GpuTier.ULTRA, 2560, 1440); }
}
