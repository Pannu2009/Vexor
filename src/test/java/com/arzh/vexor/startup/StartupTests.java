package com.arzh.vexor.startup;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class StartupTests{
 static int checks=0;
 static void ok(boolean c,String m){checks++; if(!c) throw new AssertionError(m);}
 public static void main(String[] a){
  // lazy order: deps first, at most once
  DeferredInit d=new DeferredInit(); List<String> order=new ArrayList<>();
  d.register("c",()->order.add("c"),"b");
  d.register("a",()->order.add("a"));
  d.register("b",()->order.add("b"),"a");
  d.drain(Long.MAX_VALUE/2);
  ok(order.equals(List.of("a","b","c")),"dependency order "+order);
  d.drain(Long.MAX_VALUE/2);
  ok(order.size()==3,"at most once");
  // fail-open: throwing task, dependent skipped, unrelated runs, no throw
  DeferredInit d2=new DeferredInit(); AtomicInteger ran=new AtomicInteger();
  d2.register("bad",()->{throw new RuntimeException("boom");});
  d2.register("child",ran::incrementAndGet,"bad");
  d2.register("free",ran::incrementAndGet);
  d2.drain(Long.MAX_VALUE/2);
  ok(d2.stateOf("bad")==DeferredInit.TaskState.FAILED,"failed state");
  ok(d2.stateOf("child")==DeferredInit.TaskState.SKIPPED,"dependent skipped");
  ok(d2.stateOf("free")==DeferredInit.TaskState.DONE,"unrelated done");
  ok(ran.get()==1,"only free ran");
  // cycle never runs, pending reported
  DeferredInit d3=new DeferredInit();
  d3.register("x",()->{},"y"); d3.register("y",()->{},"x");
  ok(d3.drain(Long.MAX_VALUE/2)==0,"cycle runs nothing");
  ok(d3.pendingCount()==2,"cycle pending");
  // budget drain: zero budget still runs first ready? budget 0 = one task max via deadline check after run
  DeferredInit d4=new DeferredInit(); AtomicInteger n=new AtomicInteger();
  for(int i=0;i<5;i++) d4.register("t"+i,n::incrementAndGet);
  int ranFirst=d4.drain(0);
  ok(ranFirst>=1&&ranFirst<=5,"budget drain progress "+ranFirst);
  // planner ordering + budget + progress guarantee
  var tasks=List.of(
    new StartupPlanner.PlannedTask("low",1,5,0),
    new StartupPlanner.PlannedTask("high",10,5,1),
    new StartupPlanner.PlannedTask("mid",5,5,2));
  var plan=StartupPlanner.plan(tasks,new StartupBudget(10));
  ok(plan.scheduled().size()==2&&plan.scheduled().get(0).id().equals("high"),"priority first");
  ok(plan.deferred().size()==1&&plan.deferred().get(0).id().equals("low"),"low deferred");
  var plan2=StartupPlanner.plan(tasks,new StartupBudget(1));
  ok(plan2.scheduled().size()==1&&plan2.scheduled().get(0).id().equals("high"),"progress guarantee");
  // deterministic tie-break by sequence
  var ties=List.of(new StartupPlanner.PlannedTask("b",5,1,7),new StartupPlanner.PlannedTask("a",5,1,3));
  ok(StartupPlanner.plan(ties,new StartupBudget(10)).scheduled().get(0).id().equals("a"),"tie by sequence");
  System.out.println("StartupTests: "+checks+" checks passed");
 }
}
