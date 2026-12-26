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
  private long coalesced,dropped; private int generation;
  public DirtyTracker(int cap){this.cap=Math.max(16,cap);}
  public synchronized void mark(int x,int y,int z,long now,boolean neighbours){
   markOne(x,y,z,now);
   if(neighbours){markOne(x+1,y,z,now);markOne(x-1,y,z,now);markOne(x,y+1,z,now);markOne(x,y-1,z,now);markOne(x,y,z+1,now);markOne(x,y,z-1,now);}
  }
  private void markOne(int x,int y,int z,long now){
   long k=pack(x,y,z); Section old=map.get(k);
   if(old!=null){coalesced++;map.put(k,new Section(x,y,z,old.dirtySinceMs(),++generation));return;}
   if(map.size()>=cap){var it=map.keySet().iterator();it.next();it.remove();dropped++;}
   map.put(k,new Section(x,y,z,now,++generation));
  }
  public synchronized int size(){return map.size();}
  public synchronized long coalesced(){return coalesced;}
  public synchronized long dropped(){return dropped;}
  public synchronized void clear(){map.clear();}
  /** Drain up to budget, nearest first, but anything waiting >2s goes first (no starvation). */
  public synchronized List<Section> drain(int budget,double camSecX,double camSecY,double camSecZ,long now){
   if(budget<=0||map.isEmpty())return List.of();
   List<Section> all=new ArrayList<>(map.values());
   all.sort(Comparator.comparingDouble(s->score(s,camSecX,camSecY,camSecZ,now)));
   List<Section> out=all.subList(0,Math.min(budget,all.size()));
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
  if(lastFrameMs>50)return 1; if(lastFrameMs>33)return Math.min(2,max);
  if(lastFrameMs>20)return Math.min(4,max); if(lastFrameMs>12)return Math.min(8,max);
  return max;
 }
 /** Frustum planes (a,b,c,d) x6; section AABB test, fail-open on bad input. */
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
