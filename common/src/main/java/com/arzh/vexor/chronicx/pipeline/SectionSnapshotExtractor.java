package com.arzh.vexor.chronicx.pipeline;
import com.arzh.vexor.chronicx.meshing.*;
import java.util.*;
/**
 * Main-thread snapshot extraction: copies the section plus its 1-cell shell
 * (18^3 = 5832 cells) out of a WorldProbe into an immutable SectionSnapshot.
 * Bounded work: exactly 5832 samples and 5832*4 tint reads, no allocation
 * beyond the snapshot arrays. Workers never touch the probe.
 */
public final class SectionSnapshotExtractor{
 public static final class ExtractionException extends RuntimeException{
  public ExtractionException(String m,Throwable c){super(m,c);}}
 /** Empty when the centre is unloaded, or (REQUIRE_SHELL) any shell neighbour is unloaded. */
 public Optional<SectionSnapshot> extract(SectionCoord coord,long generation,WorldProbe probe,MissingNeighbourPolicy policy){
  Objects.requireNonNull(coord);Objects.requireNonNull(probe);Objects.requireNonNull(policy);
  if(!probe.isSectionLoaded(coord))return Optional.empty();
  boolean[][][] loaded=new boolean[3][3][3]; int missing=0;
  for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
   boolean l=(dx==0&&dy==0&&dz==0)||probe.isSectionLoaded(coord.offset(dx,dy,dz));
   loaded[dx+1][dy+1][dz+1]=l; if(!l)missing++;}
  if(missing>0&&policy==MissingNeighbourPolicy.REQUIRE_SHELL)return Optional.empty();
  int n=SectionSnapshot.EXTENT*SectionSnapshot.EXTENT*SectionSnapshot.EXTENT;
  VoxelType[] voxels=new VoxelType[n]; BakedModel[] models=new BakedModel[n];
  boolean[] occluding=new boolean[n]; LightSample[] lights=new LightSample[n];
  FluidState[] fluids=new FluidState[n];
  int[] tints=new int[n*(SectionSnapshot.MAX_CAPTURED_TINT_INDEX+1)];
  Arrays.fill(voxels,VoxelType.AIR); Arrays.fill(lights,LightSample.DAYLIGHT); Arrays.fill(tints,0xFFFFFFFF);
  int nulls=0,nonAir=0,ox=coord.originX(),oy=coord.originY(),oz=coord.originZ();
  for(int y=-1;y<=16;y++)for(int z=-1;z<=16;z++)for(int x=-1;x<=16;x++){
   int sx=x<0?-1:(x>15?1:0),sy=y<0?-1:(y>15?1:0),sz=z<0?-1:(z>15?1:0);
   if(!loaded[sx+1][sy+1][sz+1])continue; // safe fallback already in arrays
   int wx=ox+x,wy=oy+y,wz=oz+z,i=SectionSnapshot.index(x,y,z);
   CellSample s;
   try{s=probe.sample(wx,wy,wz);}catch(RuntimeException e){
    throw new ExtractionException("probe failed at "+wx+","+wy+","+wz+" for "+coord,e);}
   if(s==null){nulls++;continue;}
   voxels[i]=s.voxel();models[i]=s.model();occluding[i]=s.occludes();lights[i]=s.light();fluids[i]=s.fluid();
   if(s.voxel()!=VoxelType.AIR&&x>=0&&x<16&&y>=0&&y<16&&z>=0&&z<16)nonAir++;
   if(s.model()!=null||s.fluid()!=null)
    for(int t=0;t<=SectionSnapshot.MAX_CAPTURED_TINT_INDEX;t++)
     tints[i*(SectionSnapshot.MAX_CAPTURED_TINT_INDEX+1)+t]=probe.tintArgb(wx,wy,wz,t);
  }
  return Optional.of(new SectionSnapshot(coord,generation,voxels,models,occluding,lights,fluids,tints,missing,nulls,nonAir));
 }
}
