package com.arzh.vexor.memory;
import java.util.concurrent.atomic.AtomicInteger;
public final class MemoryTests{
 static int checks=0;
 static void ok(boolean c,String m){checks++; if(!c) throw new AssertionError(m);}
 public static void main(String[] a){
  // dedup hit: identical instance, supplier once
  CanonicalPool<String,byte[]> pool=new CanonicalPool<>(4);
  AtomicInteger calls=new AtomicInteger();
  byte[] x=pool.canonical("k",()->{calls.incrementAndGet();return new byte[]{1};});
  byte[] y=pool.canonical("k",()->{calls.incrementAndGet();return new byte[]{2};});
  ok(x==y,"dedup identity"); ok(calls.get()==1,"supplier once");
  ok(pool.counters().snapshot().hits()==1,"hit counted");
  // eviction bound
  for(int i=0;i<10;i++){int v=i;pool.canonical("k"+i,()->new byte[]{(byte)v});}
  ok(pool.size()<=4,"pool bound"); ok(pool.counters().snapshot().evictions()>0,"evictions counted");
  // gate off: no dedup
  pool.setEnabled(false);
  ok(pool.canonical("k",()->new byte[]{9})!=x,"gate off bypass");
  // bounded store byte+entry bounds, accounting exact
  BoundedStore<String,byte[]> store=new BoundedStore<>(3,10,b->b.length);
  store.put("a",new byte[4]); store.put("b",new byte[4]); store.put("c",new byte[4]);
  ok(store.size()<=3,"entry bound");
  ok(store.accountant().snapshot().bytes()<=10,"byte bound");
  ok(store.accountant().snapshot().entries()==store.size(),"accounting entries exact");
  long sum=0; // a evicted (eldest) expected
  ok(store.get("a")==null,"eldest evicted");
  ok(store.get("c")!=null,"newest resident");
  // oversize fail-open
  ok(!store.put("big",new byte[11]),"oversize not stored");
  ok(store.counters().snapshot().oversizeRejections()==1,"oversize counted");
  // replace accounting
  BoundedStore<String,byte[]> s2=new BoundedStore<>(10,100,b->b.length);
  s2.put("k",new byte[5]); s2.put("k",new byte[7]);
  ok(s2.accountant().snapshot().bytes()==7,"replace accounting");
  s2.clear(); ok(s2.accountant().snapshot().bytes()==0&&s2.size()==0,"clear accounting");
  System.out.println("MemoryTests: "+checks+" checks passed");
 }
}
