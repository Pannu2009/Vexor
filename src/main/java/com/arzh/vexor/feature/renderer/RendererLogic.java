/* VEXOR - All Rights Reserved. Own implementation; behaviour reference only, no Majium/Sodium code copied. Runtime NOT_RUN. */
package com.arzh.vexor.feature.renderer;
import java.util.*;
/** Pure renderer scheduling/culling logic: section store, dirty coalescing,
 * rebuild priority, frame budget, frustum test, batch planning.
 * Vanilla still meshes/draws terrain in this stage (fail-open): VEXOR owns
 * scheduling decisions, visibility bookkeeping and diagnostics, and never
 * cancels a vanilla rebuild, so a bug here cannot make chunks invisible. */
public final class RendererLogic {
 private RendererLogic(){}
 public static long pack(int x,int y,int z){return ((long)(x&0x3FFFFF)<<42)|((long)(y&0xFFFFF)<<22)|(z&0x3FFFFFL);}
 public static int unpackX(long k){return (int)(k>>42)<<10>>10;}
 public static int unpackY(long k){return (int)(k>>22&0xFFFFF)<<12>>12;}
 public static int unpackZ(long k){return (int)(k&0x3FFFFF)<<10>>10;}
 public record Section(int x,int y,int z,long dirtySinceMs,int generation){}
 /** Bounded dirty-section store with neighbour propagation + coalescing. */
 public static final class DirtyTracker{
  private final int cap; private final LinkedHashMap<Long,Section> map=new LinkedHashMap<>();
  private long coalesced,spilled; private int generation; private long epoch;
  public DirtyTracker(int cap){this.cap=Math.max(16,cap);}
  /** Mark dirty (+6 neighbours if asked). Returns sections evicted by the
   * bound, oldest first: the caller MUST hand those straight to vanilla
   * (spill), so a dirty section is never silently lost to overflow. */
  public synchronized List<Section> mark(int x,int y,int z,long now,boolean neighbours){
   List<Section> spill=new ArrayList<>();
   markOne(x,y,z,now,spill);
   if(neighbours){markOne(x+1,y,z,now,spill);markOne(x-1,y,z,now,spill);markOne(x,y+1,z,now,spill);markOne(x,y-1,z,now,spill);markOne(x,y,z+1,now,spill);markOne(x,y,z-1,now,spill);}
   return spill;
  }
  private void markOne(int x,int y,int z,long now,List<Section> spill){
   long k=pack(x,y,z); Section old=map.get(k);
   // Coalesce: keep the earliest dirty-since (anti-starvation age is not
   // reset by re-dirtying), bump generation so stale drains are visible.
   if(old!=null){coalesced++;map.put(k,new Section(x,y,z,old.dirtySinceMs(),++generation));return;}
   if(map.size()>=cap){var it=map.values().iterator();spill.add(it.next());it.remove();spilled++;}
   map.put(k,new Section(x,y,z,now,++generation));
  }
  public synchronized int size(){return map.size();}
  public synchronized long coalesced(){return coalesced;}
  public synchronized long spilled(){return spilled;}
  public synchronized long epoch(){return epoch;}
  /** Remove and return every pending section (flush-to-vanilla path). */
  public synchronized List<Section> drainAll(){List<Section> out=List.copyOf(map.values());map.clear();return out;}
  /** Clear only when vanilla itself rebuilds/discards everything
   * (allChanged / level unload): pending marks are superseded, and the
   * caller flushes first whenever a renderer is still reachable. */
  public synchronized void clearSuperseded(){map.clear();epoch++;}
  /** Hard maximum hold: anything held this long is issued regardless of
   * budget, so slow frames can never strand terrain (R6-14). Issuing is
   * a cheap vanilla dirty-mark; vanilla's own compile budget paces meshing. */
  public static final long MAX_HOLD_MS=1000;
  /** Drain up to budget (nearest/oldest first) PLUS every section past
   * MAX_HOLD_MS, however many that is. Remainder stays held. */
  public synchronized List<Section> drain(int budget,double camSecX,double camSecY,double camSecZ,long now){
   if(map.isEmpty())return List.of();
   List<Section> all=new ArrayList<>(map.values());
   all.sort(Comparator.comparingDouble(s->score(s,camSecX,camSecY,camSecZ,now)));
   List<Section> out=new ArrayList<>();
   for(Section s:all){
    if(out.size()<Math.max(0,budget)||now-s.dirtySinceMs()>=MAX_HOLD_MS)out.add(s);
   }
   for(Section s:out)map.remove(pack(s.x(),s.y(),s.z()));
   return List.copyOf(out);
  }
  static double score(Section s,double cx,double cy,double cz,long now){
   double dx=s.x()-cx,dy=s.y()-cy,dz=s.z()-cz; double dist=Math.sqrt(dx*dx+dy*dy+dz*dz);
   long age=Math.max(0,now-s.dirtySinceMs());
   return age>2000? -1000.0-age : dist - Math.min(8.0,age/250.0);
  }
 }
 /** Adaptive per-frame rebuild budget: shrinks when frames are slow. */
 public static int frameBudget(double lastFrameMs,int configuredMax){
  int max=Math.max(1,configuredMax);
  if(!(lastFrameMs>0)||Double.isNaN(lastFrameMs))return Math.min(8,max);
  // Floor of 4 (when configured): budget 1-2 on slow low-end frames
  // strands terrain; MAX_HOLD_MS deadline is the hard backstop.
  if(lastFrameMs>50)return Math.min(4,max); if(lastFrameMs>33)return Math.min(4,max);
  if(lastFrameMs>20)return Math.min(8,max); if(lastFrameMs>12)return Math.min(8,max);
  return max;
 }
 /** Sink for issuing a section to vanilla; may throw. */
 public interface SectionSink{void issue(Section s);}
 /** Issue every section, per-section fault isolation: a throw on one
  * section never loses it or the rest. Returns the failures (in order)
  * for the caller to re-hold/retry; issued+failures == input (R6-13). */
 public static List<Section> issueAll(List<Section> sections,SectionSink sink){
  List<Section> failures=new ArrayList<>();
  for(Section s:sections){try{sink.issue(s);}catch(RuntimeException|LinkageError e){failures.add(s);}}
  return failures;
 }
 /** Render-frame interval EMA. Samples <=0 or >250ms (menu pause, world
   * load, tab-out) are ignored so a pause cannot poison the budget.
   * Client-tick intervals must never be fed here: ticks are 50ms by
   * design and would pin the budget at its floor. */
 public static double frameEma(double prevEmaMs,double sampleMs){
  if(!(sampleMs>0)||sampleMs>250||Double.isNaN(sampleMs))return prevEmaMs;
  if(!(prevEmaMs>0)||Double.isNaN(prevEmaMs))return sampleMs;
  return prevEmaMs+0.2*(sampleMs-prevEmaMs);
 }
 /** DISCONNECTED logic (no render hook calls this). Frustum planes (a,b,c,d) x6; section AABB test, fail-open on bad input. */
 public static boolean sectionVisible(double[] planes,int sx,int sy,int sz){
  if(planes==null||planes.length<24)return true;
  double minX=sx*16.0,minY=sy*16.0,minZ=sz*16.0,maxX=minX+16,maxY=minY+16,maxZ=minZ+16;
  for(int i=0;i<6;i++){double a=planes[i*4],b=planes[i*4+1],c=planes[i*4+2],d=planes[i*4+3];
   if(!Double.isFinite(a+b+c+d))return true;
   double px=a>=0?maxX:minX,py=b>=0?maxY:minY,pz=c>=0?maxZ:minZ;
   if(a*px+b*py+c*pz+d<0)return false;}
  return true;
 }
 /** Batch plan: group visible sections by render layer, count state changes saved vs per-section. */
 public record BatchPlan(int sections,int batches,int stateChangesSaved){}
 public static BatchPlan planBatches(int[] layerCounts){
  if(layerCounts==null)return new BatchPlan(0,0,0);
  int total=0,batches=0; for(int n:layerCounts){if(n>0){total+=n;batches++;}}
  return new BatchPlan(total,batches,Math.max(0,total-batches));
 }
 /** Face culling rule: hide face only against opaque full cube; everything else draws. */
 public static boolean faceHidden(boolean neighbourOpaqueFullCube,boolean neighbourSameFluid,boolean selfFluid){
  if(selfFluid)return neighbourSameFluid;
  return neighbourOpaqueFullCube;
 }
}
