package com.arzh.vexor.chronicx.pipeline;
import java.util.*;
import java.util.concurrent.CompletableFuture;
/**
 * Host-facing glue shaped like the Phase 2 SnapshotSource seam, without game
 * types: capture on the main thread, submit to workers, drain on the main
 * thread and hand outcomes to the registry/upload lane.
 */
public final class PipelineBridge{
 public enum CaptureResult{SUBMITTED,NOT_LOADED_OR_MISSING_SHELL}
 public record Submission(CaptureResult result,CompletableFuture<MeshOutcome> future,SectionSnapshot snapshot){}
 private final SectionSnapshotExtractor extractor=new SectionSnapshotExtractor();
 private final MeshPipeline pipeline;
 public PipelineBridge(MeshPipeline p){pipeline=Objects.requireNonNull(p);}
 public Submission captureAndSubmit(SectionCoord coord,long generation,WorldProbe probe,
     MissingNeighbourPolicy policy,MeshPipeline.Options options){
  Optional<SectionSnapshot> snap=extractor.extract(coord,generation,probe,policy);
  if(snap.isEmpty())return new Submission(CaptureResult.NOT_LOADED_OR_MISSING_SHELL,null,null);
  return new Submission(CaptureResult.SUBMITTED,pipeline.submit(snap.get(),options),snap.get());}
 public MeshPipeline pipeline(){return pipeline;}
}
