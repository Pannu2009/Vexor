package com.arzh.vexor.chronicx.pipeline;
import com.arzh.vexor.chronicx.meshing.*;
import java.util.Objects;
/**
 * Immutable 18x18x18 snapshot (section + 1-cell shell) implementing both the
 * Phase 1 voxel view and the Phase 2 cell view, plus captured tints.
 * Safe to read from worker threads; arrays are never exposed or mutated.
 */
public final class SectionSnapshot implements CellView,VoxelSectionSnapshot{
 public static final int SIZE=16,MIN=-1,MAX=16;
 static final int EXTENT=SIZE+2;
 public static final int MAX_CAPTURED_TINT_INDEX=3;
 private final SectionCoord coord; private final long generation;
 private final VoxelType[] voxels; private final BakedModel[] models;
 private final boolean[] occluding; private final LightSample[] lights;
 private final FluidState[] fluids; private final int[] tints; // [cell][tintIndex 0..3]
 private final int missingNeighbourSections; private final int nullSamples; private final int nonAirCells;
 SectionSnapshot(SectionCoord c,long g,VoxelType[] v,BakedModel[] m,boolean[] o,LightSample[] l,FluidState[] f,int[] t,int missing,int nulls,int nonAir){
  coord=c;generation=g;voxels=v;models=m;occluding=o;lights=l;fluids=f;tints=t;missingNeighbourSections=missing;nullSamples=nulls;nonAirCells=nonAir;}
 static int index(int x,int y,int z){return ((y+1)*EXTENT+(z+1))*EXTENT+(x+1);}
 static void check(int x,int y,int z){if(x<MIN||x>MAX||y<MIN||y>MAX||z<MIN||z>MAX)throw new IllegalArgumentException("coord out of range ["+MIN+".."+MAX+"]: "+x+","+y+","+z);}
 public SectionCoord coord(){return coord;} public long generation(){return generation;}
 public int missingNeighbourSections(){return missingNeighbourSections;}
 public int nullSamples(){return nullSamples;} public int nonAirCells(){return nonAirCells;}
 public boolean shellComplete(){return missingNeighbourSections==0;}
 public VoxelType voxelAt(int x,int y,int z){check(x,y,z);return voxels[index(x,y,z)];}
 public BakedModel modelAt(int x,int y,int z){check(x,y,z);return models[index(x,y,z)];}
 public boolean occludes(int x,int y,int z){check(x,y,z);return occluding[index(x,y,z)];}
 public LightSample lightAt(int x,int y,int z){check(x,y,z);return lights[index(x,y,z)];}
 public FluidState fluidAt(int x,int y,int z){check(x,y,z);return fluids[index(x,y,z)];}
 /** Captured tints; indices above MAX_CAPTURED_TINT_INDEX and out-of-shell queries return white. */
 public TintSource tintSource(){return (x,y,z,tintIndex)->{
   if(tintIndex<0||tintIndex>MAX_CAPTURED_TINT_INDEX||x<MIN||x>MAX||y<MIN||y>MAX||z<MIN||z>MAX)return 0xFFFFFFFF;
   return tints[index(x,y,z)*(MAX_CAPTURED_TINT_INDEX+1)+tintIndex];};}
 public String toString(){return "SectionSnapshot["+coord+" gen="+generation+" nonAir="+nonAirCells+" missingShell="+missingNeighbourSections+"]";}
}
