package com.arzh.vexor;
import com.arzh.vexor.feature.renderer.RendererLogic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RendererLogicTest {
 @Test void packRoundTrip(){long k=RendererLogic.pack(-3,7,-123);assertEquals(-3,RendererLogic.unpackX(k));assertEquals(7,RendererLogic.unpackY(k));assertEquals(-123,RendererLogic.unpackZ(k));}
 @Test void dirtyCoalescesAndNeighbours(){var d=new RendererLogic.DirtyTracker(100);d.mark(0,0,0,1000,true);assertEquals(7,d.size());d.mark(0,0,0,2000,false);assertEquals(7,d.size());assertEquals(1,d.coalesced());}
 @Test void drainNearestAndStarvation(){var d=new RendererLogic.DirtyTracker(100);d.mark(50,0,0,0,false);d.mark(1,0,0,9000,false);var out=d.drain(1,0,0,0,10000);assertEquals(50,out.get(0).x());}
 @Test void budgetAdaptive(){assertEquals(4,RendererLogic.frameBudget(60,16));assertEquals(16,RendererLogic.frameBudget(5,16));assertEquals(4,RendererLogic.frameBudget(40,16));assertEquals(2,RendererLogic.frameBudget(60,2));}
 @Test void frustumFailOpen(){assertTrue(RendererLogic.sectionVisible(null,0,0,0));double[] p=new double[24];assertTrue(RendererLogic.sectionVisible(p,0,0,0));p[3]=-1000;assertFalse(RendererLogic.sectionVisible(p,0,0,0));}
 @Test void batchAndFace(){assertEquals(2,RendererLogic.planBatches(new int[]{5,0,3}).batches());assertTrue(RendererLogic.faceHidden(true,false,false));assertFalse(RendererLogic.faceHidden(false,false,false));assertTrue(RendererLogic.faceHidden(false,true,true));}
 @Test void boundedSpillsNeverLoses(){var d=new RendererLogic.DirtyTracker(16);int spilled=0;for(int i=0;i<100;i++)spilled+=d.mark(i,0,0,i,false).size();assertEquals(16,d.size());assertEquals(84,spilled);assertEquals(84,d.spilled());assertEquals(100,d.size()+spilled);}
 @Test void neighbourSpillAccounted(){var d=new RendererLogic.DirtyTracker(16);int spilled=0;for(int i=0;i<20;i++)spilled+=d.mark(i*4,0,0,i,true).size();assertTrue(d.size()<=16);assertEquals(spilled,d.spilled());}
 @Test void coalesceKeepsAgeBumpsGeneration(){var d=new RendererLogic.DirtyTracker(100);d.mark(0,0,0,1000,false);int g1=d.drainAll().get(0).generation();d.mark(0,0,0,1000,false);d.mark(0,0,0,9000,false);var s=d.drainAll().get(0);assertEquals(1000,s.dirtySinceMs());assertTrue(s.generation()>g1);}
 @Test void drainAllFlushAndEpoch(){var d=new RendererLogic.DirtyTracker(100);d.mark(1,2,3,0,true);assertEquals(7,d.drainAll().size());assertEquals(0,d.size());long e=d.epoch();d.mark(0,0,0,0,false);d.clearSuperseded();assertEquals(0,d.size());assertEquals(e+1,d.epoch());}
 @Test void frameEmaIgnoresPauseAndTickLikeSamples(){assertEquals(16.0,RendererLogic.frameEma(0,16));assertEquals(16.0,RendererLogic.frameEma(16,5000));assertEquals(16.0,RendererLogic.frameEma(16,0));double ema=RendererLogic.frameEma(16,16);assertEquals(16.0,ema);assertTrue(RendererLogic.frameEma(16,33)>16&&RendererLogic.frameEma(16,33)<33);}
 @Test void issueAllFaultIsolationConserves(){var secs=java.util.List.of(new RendererLogic.Section(0,0,0,0,1),new RendererLogic.Section(1,0,0,0,2),new RendererLogic.Section(2,0,0,0,3));int[] issued={0};var failures=RendererLogic.issueAll(secs,s->{if(s.x()==1)throw new RuntimeException("stub");issued[0]++;});assertEquals(2,issued[0]);assertEquals(1,failures.size());assertEquals(1,failures.get(0).x());assertEquals(secs.size(),issued[0]+failures.size());}
 @Test void maxHoldDeadlineDrainsAllOverdue(){var d=new RendererLogic.DirtyTracker(8192);for(int i=0;i<8192;i++)d.mark(i,0,0,0,false);var out=d.drain(4,0,0,0,RendererLogic.MAX_HOLD_MS);assertEquals(8192,out.size());assertEquals(0,d.size());}
 @Test void notYetOverdueRespectsBudget(){var d=new RendererLogic.DirtyTracker(100);for(int i=0;i<50;i++)d.mark(i,0,0,900,false);assertEquals(4,d.drain(4,0,0,0,1000).size());assertEquals(46,d.size());}
 @Test void drainRespectsBudgetAndKeepsRest(){var d=new RendererLogic.DirtyTracker(100);for(int i=0;i<10;i++)d.mark(i,0,0,1000,false);assertEquals(3,d.drain(3,0,0,0,1000).size());assertEquals(7,d.size());}
}
