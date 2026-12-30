package com.arzh.vexor.chronicx.pipeline;
/**
 * Main-thread-only seam to the live world. The NeoForge binding implements
 * this over ClientLevel (block state -> model/occlusion/fluid, light engine,
 * biome tint); pure pipeline code never sees game types. Implementations
 * must be cheap and must not retain/mutate returned samples afterwards.
 */
public interface WorldProbe{
 boolean isSectionLoaded(SectionCoord section);
 /** Sample one world block position. May return null for malformed data; extractor degrades it to air and counts it. */
 CellSample sample(int worldX,int worldY,int worldZ);
 /** Packed ARGB tint for a world position and model tint index. Default white. */
 default int tintArgb(int worldX,int worldY,int worldZ,int tintIndex){return 0xFFFFFFFF;}
}
