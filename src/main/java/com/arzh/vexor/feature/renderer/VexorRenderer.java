/* VEXOR - All Rights Reserved. Own implementation; behaviour reference only, no Majium/Sodium code copied. Runtime NOT_RUN. */
package com.arzh.vexor.feature.renderer;
import com.arzh.vexor.config.VexorConfig;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.atomic.*;
import net.minecraft.client.renderer.LevelRenderer;
/**
 * Client rebuild scheduler (rc6). Actual scheduling work, not observation:
 * LevelRendererMixin intercepts vanilla setSectionDirty; while enabled the
 * vanilla call is cancelled and the section is held in DirtyTracker
 * (coalesced, neighbour-propagated, generation-stamped). Once per RENDER
 * frame (RenderFrameEvent.Pre, never the 20Hz client tick) up to the
 * adaptive frame budget of held sections, nearest first with
 * anti-starvation ageing, is re-issued to vanilla setSectionDirty, and
 * vanilla meshes/draws as usual. VEXOR has no mesh/buffer replacement.
 *
 * Never-lose-dirty contract:
 * - overflow evictions spill straight back to vanilla at mark time;
 * - disabling (config/module gate) flushes every pending section;
 * - allChanged flushes first, then vanilla rebuilds everything anyway;
 * - issue/flush throws are fault-isolated per section; failures are
 *   stranded and retried, spill returns are never discarded (R6-13);
 * - hard max hold 1000ms: overdue sections issue regardless of budget,
 *   budget floor 4, neighbour expansion default OFF (R6-14);
 * - level unload flushes if the renderer is reachable, then clears:
 *   the old level is discarded and the next level allChanged-rebuilds,
 *   so no stale terrain can survive the transition;
 * - any exception while intercepting fails open (vanilla call proceeds).
 * Renderer culling/batching logic in RendererLogic is DISCONNECTED:
 * no frustum/draw hook calls it; no such claim is made.
 * Render thread only (mixin + frame/tick events all run there).
 */
public final class VexorRenderer {
 private static final RendererLogic.DirtyTracker DIRTY=new RendererLogic.DirtyTracker(8192);
 private static final AtomicLong frames=new AtomicLong(),ticks=new AtomicLong(),
  dirtyEvents=new AtomicLong(),blockDirtyEvents=new AtomicLong(),held=new AtomicLong(),
  issued=new AtomicLong(),spilled=new AtomicLong(),flushed=new AtomicLong(),
  allChanged=new AtomicLong(),unloads=new AtomicLong();
 private static volatile WeakReference<LevelRenderer> rendererRef;
 private static volatile boolean issuing; // re-entrancy guard for our own re-issues
 private static volatile boolean wasEnabled;
 private static volatile long lastFrameNs; private static volatile double frameEmaMs;
 /** Sections whose issue to vanilla threw, or spill evictions that could
  * not be issued: retried first next frame/flush, never discarded.
  * Guarded by STRANDED lock; bounded by tracker cap + one drain. */
 private static final java.util.ArrayList<RendererLogic.Section> STRANDED=new java.util.ArrayList<>();
 private VexorRenderer(){}
 public static boolean enabled(){return VexorConfig.moduleAllowed("renderer")&&VexorConfig.rendererScheduler;}

 /** Mixin hook. Returns true when VEXOR took ownership (cancel vanilla). */
 public static boolean onSectionDirty(LevelRenderer renderer,int x,int y,int z){
  if(issuing)return false; // our own re-issue: let vanilla have it
  if(renderer!=null)rendererRef=new WeakReference<>(renderer);
  dirtyEvents.incrementAndGet();
  if(!enabled()){flushPending();return false;}
  wasEnabled=true;
  List<RendererLogic.Section> spill=DIRTY.mark(x,y,z,System.currentTimeMillis(),VexorConfig.rendererNeighbourDirty);
  held.incrementAndGet();
  if(!spill.isEmpty()){spilled.addAndGet(spill.size());strand(issue(spill));}
  return true;
 }
 /** Observation only: vanilla setBlockDirty expands to setSectionDirty
  * calls itself, which are intercepted above; marking here too would
  * double-count. If a future version bypasses setSectionDirty, vanilla
  * still handles it directly, so nothing can be lost either way. */
 public static void onBlockDirty(int bx,int by,int bz){blockDirtyEvents.incrementAndGet();}
 public static void onAllChanged(LevelRenderer renderer){
  if(renderer!=null)rendererRef=new WeakReference<>(renderer);
  allChanged.incrementAndGet();
  flushPending(); // hand back first; vanilla rebuilds all next
  DIRTY.clearSuperseded();
 }
 public static void onLevelUnload(){
  unloads.incrementAndGet();
  flushPending();
  DIRTY.clearSuperseded(); // old level discarded; next level allChanged
  lastFrameNs=0; frameEmaMs=0;
 }
 /** Client tick (20Hz): lifecycle only. Never feeds the frame budget. */
 public static void onClientTick(boolean inWorld){
  ticks.incrementAndGet();
  if(!inWorld&&DIRTY.size()>0)flushPending();
  if(wasEnabled&&!enabled())flushPending();
  wasEnabled=enabled();
 }
 /** Render frame: real frame interval drives the adaptive budget, then
  * the budgeted nearest/oldest held sections are issued to vanilla. */
 public static void onRenderFrame(double camX,double camY,double camZ){
  long now=System.nanoTime();
  if(lastFrameNs!=0)frameEmaMs=RendererLogic.frameEma(frameEmaMs,(now-lastFrameNs)/1_000_000.0);
  lastFrameNs=now; frames.incrementAndGet();
  if(!enabled()){if(wasEnabled)flushPending();wasEnabled=false;return;}
  wasEnabled=true;
  retryStranded();
  if(DIRTY.size()==0)return;
  int budget=RendererLogic.frameBudget(frameEmaMs,VexorConfig.rendererRebuildBudget);
  List<RendererLogic.Section> out=DIRTY.drain(budget,camX/16.0,camY/16.0,camZ/16.0,System.currentTimeMillis());
  if(!out.isEmpty())strand(issue(out));
 }
 /** Issue to vanilla with per-section fault isolation (R6-13).
  * Returns failures for stranding/retry; counts only real issues.
  * No renderer reachable: everything is a failure (caller strands it),
  * nothing is re-held into the tracker where eviction could lose it. */
 private static List<RendererLogic.Section> issue(List<RendererLogic.Section> sections){
  LevelRenderer renderer=rendererRef==null?null:rendererRef.get();
  if(renderer==null)return sections;
  issuing=true;
  try{
   List<RendererLogic.Section> failures=RendererLogic.issueAll(sections,
    s->renderer.setSectionDirty(s.x(),s.y(),s.z()));
   issued.addAndGet(sections.size()-failures.size());
   return failures;
  }finally{issuing=false;}
 }
 private static void strand(List<RendererLogic.Section> failures){
  if(failures.isEmpty())return;
  synchronized(STRANDED){STRANDED.addAll(failures);}
 }
 private static void retryStranded(){
  List<RendererLogic.Section> retry;
  synchronized(STRANDED){if(STRANDED.isEmpty())return;retry=List.copyOf(STRANDED);STRANDED.clear();}
  strand(issue(retry));
 }
 static int strandedCount(){synchronized(STRANDED){return STRANDED.size();}}
 /** Hand every pending section back to vanilla. If no renderer is
  * reachable the sections stay held (not cleared) until one is, except
  * on unload/allChanged where the caller then clears as superseded. */
 public static void flushPending(){
  retryStranded();
  if(DIRTY.size()==0)return;
  if(rendererRef==null||rendererRef.get()==null)return; // stay held, not cleared
  List<RendererLogic.Section> all=DIRTY.drainAll();
  List<RendererLogic.Section> failures=issue(all);
  flushed.addAndGet(all.size()-failures.size());
  strand(failures); // throw mid-flush loses nothing (R6-13)
 }
 public static String summary(){
  return "renderer enabled="+enabled()+" frames="+frames.get()+" ticks="+ticks.get()
   +" dirtyEvents="+dirtyEvents.get()+" blockDirtyEvents="+blockDirtyEvents.get()
   +" held="+held.get()+" pending="+DIRTY.size()+" stranded="+strandedCount()
   +" hookObserved="+(dirtyEvents.get()>0)+" coalesced="+DIRTY.coalesced()
   +" issued="+issued.get()+" spilled="+spilled.get()+" flushed="+flushed.get()
   +" allChanged="+allChanged.get()+" unloads="+unloads.get()+" epoch="+DIRTY.epoch()
   +" frameEmaMs="+String.format(java.util.Locale.ROOT,"%.2f",frameEmaMs)
   +" budget="+RendererLogic.frameBudget(frameEmaMs,VexorConfig.rendererRebuildBudget)
   +" stage=dirty-intercept+priority-reissue-to-vanilla vanilla-mesher"
   +" renderer-culling=DISCONNECTED batching=DISCONNECTED runtime=NOT_RUN";
 }
}
