package com.arzh.vexor.chronicx.pipeline;
import com.arzh.vexor.chronicx.meshing.*;
import java.util.Objects;
/** One cell as read on the main thread during snapshot capture. Model/fluid may be null (none). */
public record CellSample(VoxelType voxel,BakedModel model,boolean occludes,LightSample light,FluidState fluid){
 public static final CellSample AIR=new CellSample(VoxelType.AIR,null,false,LightSample.DAYLIGHT,null);
 public CellSample{Objects.requireNonNull(voxel,"voxel"); if(light==null)light=LightSample.DAYLIGHT;}
 public static CellSample opaqueCube(BakedModel m){return new CellSample(VoxelType.OPAQUE,m,true,LightSample.DAYLIGHT,null);}
}
