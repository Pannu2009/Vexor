package com.arzh.vexor.chronicx.pipeline;
import com.arzh.vexor.chronicx.meshing.*;
/** Terminal result of one mesh job. Result fields are non-null only for COMPLETED. */
public record MeshOutcome(SectionCoord coord,long generation,Status status,
    LayeredMeshResult layered,MeshResult voxel,Throwable error,
    long queueNanos,long meshNanos,String workerThread){
 public enum Status{COMPLETED,SUPERSEDED,CANCELLED,REJECTED,FAILED}
 public boolean isCompleted(){return status==Status.COMPLETED;}
 public boolean isEmptyMesh(){return isCompleted()&&layered.isEmpty()&&(voxel==null||voxel.isEmpty());}
 static MeshOutcome of(SectionSnapshot s,Status st){return new MeshOutcome(s.coord(),s.generation(),st,null,null,null,0,0,null);}
}
