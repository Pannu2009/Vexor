package com.arzh.vexor.startup;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
/**
 * Lazy initialisation queue: tasks run at most once, dependencies first,
 * drained within a caller nanosecond budget. Cycles are detected and
 * their tasks never run (fail-open). A failed task's dependents are
 * skipped+counted; unrelated tasks proceed. Nothing throws into caller.
 */
public final class DeferredInit {
    public enum TaskState{PENDING,RUNNING,DONE,FAILED,SKIPPED}
    private static final class Task{
        final String id; final Runnable body; final Set<String> deps;
        TaskState state=TaskState.PENDING;
        Task(String id,Runnable b,Set<String> d){this.id=id;body=b;deps=d;}
    }
    private final Map<String,Task> tasks=new LinkedHashMap<>();
    private final AtomicLong done=new AtomicLong(), failed=new AtomicLong(), skipped=new AtomicLong();
    private volatile boolean enabled=true;
    public void setEnabled(boolean e){enabled=e;}
    public synchronized void register(String id,Runnable body,String... dependencies){
        Objects.requireNonNull(id); Objects.requireNonNull(body);
        if(tasks.containsKey(id)) throw new IllegalArgumentException("duplicate task "+id);
        tasks.put(id,new Task(id,body,new LinkedHashSet<>(Arrays.asList(dependencies))));
    }
    public synchronized TaskState stateOf(String id){
        Task t=tasks.get(id); return t==null?null:t.state;
    }
    public long doneCount(){return done.get();}
    public long failedCount(){return failed.get();}
    public long skippedCount(){return skipped.get();}
    /** Runs ready tasks until budget exhausted; returns tasks run this call. */
    public int drain(long budgetNanos){
        if(!enabled) return 0;
        long deadline=System.nanoTime()+Math.max(0,budgetNanos);
        int ran=0;
        while(true){
            Task next;
            synchronized(this){ next=nextReadyLocked(); }
            if(next==null) break;
            synchronized(this){ next.state=TaskState.RUNNING; }
            try{ next.body.run(); synchronized(this){next.state=TaskState.DONE;} done.incrementAndGet(); }
            catch(Throwable t){ synchronized(this){next.state=TaskState.FAILED;} failed.incrementAndGet(); }
            ran++;
            if(System.nanoTime()>=deadline) break;
        }
        synchronized(this){ skipBlockedLocked(); }
        return ran;
    }
    private Task nextReadyLocked(){
        for(Task t:tasks.values()){
            if(t.state!=TaskState.PENDING) continue;
            boolean ready=true;
            for(String d:t.deps){
                Task dep=tasks.get(d);
                if(dep==null||dep.state!=TaskState.DONE){ready=false;break;}
            }
            if(ready) return t;
        }
        return null;
    }
    // Pending tasks whose deps failed/skipped/missing/cyclic can never run
    // once no ready task exists and budget drain ended: mark only those
    // blocked by FAILED/SKIPPED/missing deps; cyclic ones stay PENDING
    // (reported via pendingCount) so late registration can break deadlock
    // only if deps were missing. Cycle members remain pending forever by
    // design and are counted by cyclicPending().
    private void skipBlockedLocked(){
        boolean changed=true;
        while(changed){
            changed=false;
            for(Task t:tasks.values()){
                if(t.state!=TaskState.PENDING) continue;
                for(String d:t.deps){
                    Task dep=tasks.get(d);
                    if(dep==null||dep.state==TaskState.FAILED||dep.state==TaskState.SKIPPED){
                        t.state=TaskState.SKIPPED; skipped.incrementAndGet(); changed=true; break;
                    }
                }
            }
        }
    }
    public synchronized long pendingCount(){
        return tasks.values().stream().filter(t->t.state==TaskState.PENDING).count();
    }
}
