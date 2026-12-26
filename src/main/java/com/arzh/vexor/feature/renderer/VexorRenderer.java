/* VEXOR - All Rights Reserved. Own implementation; behaviour reference only, no Majium/Sodium code copied. Runtime NOT_RUN. */
package com.arzh.vexor.feature.renderer;
import com.arzh.vexor.config.VexorConfig;
import java.util.concurrent.atomic.*;
/** Client renderer subsystem state. Fed by LevelRendererMixin hooks.
 * Stage: own scheduling/culling/batching bookkeeping over vanilla meshing.
 * Fail-open everywhere; counters exposed for diagnostics/command. */
public final class VexorRenderer {
 private static final RendererLogic.DirtyTracker DIRTY=new RendererLogic.DirtyTracker(8192);
 private static final AtomicLong frames=new AtomicLong(),dirtyEvents=new AtomicLong(),drained=new AtomicLong(),allChanged=new AtomicLong();
 private static volatile long lastFrameNs; private static volatile double lastFrameMs;
 private VexorRenderer(){}
 public static boolean enabled(){return VexorConfig.moduleAllowed("renderer")&&VexorConfig.rendererScheduler;}
 public static void onSectionDirty(int x,int y,int z){
  if(!enabled())return; dirtyEvents.incrementAndGet();
  DIRTY.mark(x,y,z,System.currentTimeMillis(),VexorConfig.rendererNeighbourDirty);
 }
 public static void onBlockDirty(int bx,int by,int bz){
  if(!enabled())return; dirtyEvents.incrementAndGet();
  DIRTY.mark(Math.floorDiv(bx,16),Math.floorDiv(by,16),Math.floorDiv(bz,16),System.currentTimeMillis(),false);
 }
 public static void onAllChanged(){allChanged.incrementAndGet();DIRTY.clear();}
 public static void onFrame(double camX,double camY,double camZ){
  long now=System.nanoTime();
  if(lastFrameNs!=0)lastFrameMs=(now-lastFrameNs)/1_000_000.0;
  lastFrameNs=now; frames.incrementAndGet();
  if(!enabled())return;
  int budget=RendererLogic.frameBudget(lastFrameMs,VexorConfig.rendererRebuildBudget);
  var out=DIRTY.drain(budget,camX/16.0,camY/16.0,camZ/16.0,System.currentTimeMillis());
  drained.addAndGet(out.size());
 }
 public static void clear(){DIRTY.clear();lastFrameNs=0;}
 public static String summary(){
  return "renderer enabled="+enabled()+" frames="+frames.get()+" dirtyEvents="+dirtyEvents.get()
   +" pending="+DIRTY.size()+" coalesced="+DIRTY.coalesced()+" dropped="+DIRTY.dropped()
   +" drained="+drained.get()+" allChanged="+allChanged.get()
   +" lastFrameMs="+String.format(java.util.Locale.ROOT,"%.2f",lastFrameMs)
   +" budget="+RendererLogic.frameBudget(lastFrameMs,VexorConfig.rendererRebuildBudget)
   +" stage=scheduler+culling+batching-bookkeeping vanilla-mesher runtime=NOT_RUN";
 }
}
