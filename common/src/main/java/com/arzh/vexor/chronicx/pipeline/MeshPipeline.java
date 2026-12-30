package com.arzh.vexor.chronicx.pipeline;
import com.arzh.vexor.chronicx.meshing.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/**
 * Worker meshing pipeline (spec 3.3): bounded priority queue, daemon workers
 * meshing snapshots only, generation-based coalescing/stale discard, and a
 * completion queue the main thread drains under a frame budget.
 * Lower priority value meshes sooner. Submitting a newer generation for a
 * section supersedes its queued job; a running stale job finishes but its
 * result is discarded as SUPERSEDED. Failures are contained per job.
 */
public final class MeshPipeline implements AutoCloseable{
 @FunctionalInterface public interface MeshFunction{LayeredMeshResult mesh(SectionSnapshot s,boolean smoothLighting)throws Exception;}
 public record Options(double priority,boolean smoothLighting,boolean includeVoxelMesh){
  public static Options defaults(double p){return new Options(p,true,true);}}
 public record Metrics(long submitted,long coalesced,long rejected,long completed,long failed,long staleDiscarded,long cancelled,int queued,int running){}
 private static final class Job implements Comparable<Job>{
  final SectionSnapshot snap;final Options opt;final long seq;final long enqueued=System.nanoTime();
  final CompletableFuture<MeshOutcome> future=new CompletableFuture<>();
  volatile boolean cancelled;
  Job(SectionSnapshot s,Options o,long q){snap=s;opt=o;seq=q;}
  public int compareTo(Job o){int c=Double.compare(opt.priority(),o.opt.priority());return c!=0?c:Long.compare(seq,o.seq);}}
 private final PriorityBlockingQueue<Job> queue=new PriorityBlockingQueue<>();
 private final ConcurrentLinkedQueue<MeshOutcome> completed=new ConcurrentLinkedQueue<>();
 private final ConcurrentHashMap<SectionCoord,Job> queuedByCoord=new ConcurrentHashMap<>();
 private final ConcurrentHashMap<SectionCoord,Long> latestGeneration=new ConcurrentHashMap<>();
 private final int capacity; private final MeshFunction meshFn; private final Thread[] workers;
 private final AtomicLong seq=new AtomicLong(),submitted=new AtomicLong(),coalesced=new AtomicLong(),
   rejected=new AtomicLong(),done=new AtomicLong(),failed=new AtomicLong(),stale=new AtomicLong(),cancelledCount=new AtomicLong();
 private final AtomicInteger queuedCount=new AtomicInteger(),running=new AtomicInteger();
 private volatile boolean closed;
 public MeshPipeline(int workerCount,int queueCapacity){this(workerCount,queueCapacity,defaultMeshFunction());}
 public MeshPipeline(int workerCount,int queueCapacity,MeshFunction fn){
  if(workerCount<1)throw new IllegalArgumentException("workerCount>=1");
  if(queueCapacity<1)throw new IllegalArgumentException("queueCapacity>=1");
  capacity=queueCapacity;meshFn=Objects.requireNonNull(fn);workers=new Thread[workerCount];
  for(int i=0;i<workerCount;i++){Thread t=new Thread(this::workerLoop,"chronicx-mesh-"+i);
   t.setDaemon(true);t.setUncaughtExceptionHandler((th,e)->System.err.println("[ChronicX] worker died: "+e));
   workers[i]=t;t.start();}}
 public static MeshFunction defaultMeshFunction(){
  SectionModelMesher m=new SectionModelMesher();
  return (s,smooth)->m.mesh(s,s.tintSource(),smooth);}
 public CompletableFuture<MeshOutcome> submit(SectionSnapshot snap,Options opt){
  Objects.requireNonNull(snap);Objects.requireNonNull(opt);submitted.incrementAndGet();
  SectionCoord c=snap.coord();long gen=snap.generation();
  long latest=latestGeneration.merge(c,gen,Math::max);
  if(gen<latest){stale.incrementAndGet();return finish(MeshOutcome.of(snap,MeshOutcome.Status.SUPERSEDED));}
  if(closed){rejected.incrementAndGet();return finish(MeshOutcome.of(snap,MeshOutcome.Status.REJECTED));}
  Job job=new Job(snap,opt,seq.getAndIncrement());
  Job old=queuedByCoord.put(c,job);
  if(old!=null){ // coalesce: replace queued older/equal generation
   if(old.snap.generation()>gen){queuedByCoord.put(c,old);stale.incrementAndGet();
    return finish(MeshOutcome.of(snap,MeshOutcome.Status.SUPERSEDED));}
   old.cancelled=true;queue.remove(old);queuedCount.decrementAndGet();coalesced.incrementAndGet();
   complete(old,MeshOutcome.of(old.snap,MeshOutcome.Status.SUPERSEDED));}
  if(queuedCount.incrementAndGet()>capacity){queuedCount.decrementAndGet();
   queuedByCoord.remove(c,job);rejected.incrementAndGet();
   return finish(MeshOutcome.of(snap,MeshOutcome.Status.REJECTED));}
  queue.offer(job);return job.future;}
 private CompletableFuture<MeshOutcome> finish(MeshOutcome o){completed.offer(o);return CompletableFuture.completedFuture(o);}
 private void complete(Job j,MeshOutcome o){completed.offer(o);j.future.complete(o);}
 /** Mark a newer generation current without submitting; queued older work is cancelled. */
 public void invalidate(SectionCoord c,long newGeneration){
  latestGeneration.merge(c,newGeneration,Math::max);
  Job old=queuedByCoord.get(c);
  if(old!=null&&old.snap.generation()<newGeneration&&queuedByCoord.remove(c,old)){
   old.cancelled=true;queue.remove(old);queuedCount.decrementAndGet();cancelledCount.incrementAndGet();
   complete(old,MeshOutcome.of(old.snap,MeshOutcome.Status.CANCELLED));}}
 public boolean cancelQueued(SectionCoord c){
  Job old=queuedByCoord.remove(c);if(old==null)return false;
  old.cancelled=true;queue.remove(old);queuedCount.decrementAndGet();cancelledCount.incrementAndGet();
  complete(old,MeshOutcome.of(old.snap,MeshOutcome.Status.CANCELLED));return true;}
 public boolean isCurrent(SectionCoord c,long gen){return latestGeneration.getOrDefault(c,Long.MIN_VALUE)<=gen;}
 private void workerLoop(){
  while(!closed||!queue.isEmpty()){
   Job job;try{job=queue.poll(50,TimeUnit.MILLISECONDS);}catch(InterruptedException e){if(closed)break;continue;}
   if(job==null)continue;
   queuedCount.decrementAndGet();queuedByCoord.remove(job.snap.coord(),job);
   if(job.cancelled)continue; // outcome already delivered at cancel time
   running.incrementAndGet();long start=System.nanoTime();
   try{
    if(!isCurrent(job.snap.coord(),job.snap.generation())){
     stale.incrementAndGet();complete(job,MeshOutcome.of(job.snap,MeshOutcome.Status.SUPERSEDED));continue;}
    LayeredMeshResult layered=meshFn.mesh(job.snap,job.opt.smoothLighting());
    MeshResult voxel=job.opt.includeVoxelMesh()?new SectionMesher().mesh(job.snap):null;
    long meshNs=System.nanoTime()-start;
    if(!isCurrent(job.snap.coord(),job.snap.generation())){
     stale.incrementAndGet();complete(job,MeshOutcome.of(job.snap,MeshOutcome.Status.SUPERSEDED));continue;}
    done.incrementAndGet();
    complete(job,new MeshOutcome(job.snap.coord(),job.snap.generation(),MeshOutcome.Status.COMPLETED,
      layered,voxel,null,start-job.enqueued,meshNs,Thread.currentThread().getName()));
   }catch(Throwable e){failed.incrementAndGet();
    complete(job,new MeshOutcome(job.snap.coord(),job.snap.generation(),MeshOutcome.Status.FAILED,
      null,null,e,start-job.enqueued,System.nanoTime()-start,Thread.currentThread().getName()));
   }finally{running.decrementAndGet();}}}
 /** Main-thread drain: at most maxItems, stops after budgetNanos (always returns >=1 if any pending). */
 public List<MeshOutcome> drainCompleted(int maxItems,long budgetNanos){
  List<MeshOutcome> out=new ArrayList<>();long start=System.nanoTime();
  while(out.size()<maxItems){MeshOutcome o=completed.poll();if(o==null)break;out.add(o);
   if(System.nanoTime()-start>=budgetNanos)break;}
  return out;}
 public Metrics metrics(){return new Metrics(submitted.get(),coalesced.get(),rejected.get(),done.get(),
   failed.get(),stale.get(),cancelledCount.get(),queuedCount.get(),running.get());}
 public int workerCount(){return workers.length;}
 /** Stop accepting, cancel queued work, let running jobs finish. Does not hang on meshing beyond join timeout in awaitTermination. */
 public void close(){if(closed)return;closed=true;
  for(Job j:new ArrayList<>(queuedByCoord.values()))cancelQueued(j.snap.coord());}
 public boolean awaitTermination(long timeoutMs)throws InterruptedException{
  long deadline=System.currentTimeMillis()+timeoutMs;
  for(Thread t:workers){long left=deadline-System.currentTimeMillis();if(left<=0)return false;t.join(left);if(t.isAlive())return false;}
  return true;}
}
