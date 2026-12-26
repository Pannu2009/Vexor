package com.arzh.vexor;
import com.arzh.vexor.feature.renderer.RendererLogic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RendererLogicTest {
 @Test void packRoundTrip(){long k=RendererLogic.pack(-3,7,-123);assertEquals(-3,RendererLogic.unpackX(k));assertEquals(7,RendererLogic.unpackY(k));assertEquals(-123,RendererLogic.unpackZ(k));}
 @Test void dirtyCoalescesAndNeighbours(){var d=new RendererLogic.DirtyTracker(100);d.mark(0,0,0,1000,true);assertEquals(7,d.size());d.mark(0,0,0,2000,false);assertEquals(7,d.size());assertEquals(1,d.coalesced());}
 @Test void drainNearestAndStarvation(){var d=new RendererLogic.DirtyTracker(100);d.mark(50,0,0,0,false);d.mark(1,0,0,9000,false);var out=d.drain(1,0,0,0,10000);assertEquals(50,out.get(0).x());}
 @Test void budgetAdaptive(){assertEquals(1,RendererLogic.frameBudget(60,16));assertEquals(16,RendererLogic.frameBudget(5,16));assertEquals(2,RendererLogic.frameBudget(40,16));}
 @Test void frustumFailOpen(){assertTrue(RendererLogic.sectionVisible(null,0,0,0));double[] p=new double[24];assertTrue(RendererLogic.sectionVisible(p,0,0,0));p[3]=-1000;assertFalse(RendererLogic.sectionVisible(p,0,0,0));}
 @Test void batchAndFace(){assertEquals(2,RendererLogic.planBatches(new int[]{5,0,3}).batches());assertTrue(RendererLogic.faceHidden(true,false,false));assertFalse(RendererLogic.faceHidden(false,false,false));assertTrue(RendererLogic.faceHidden(false,true,true));}
 @Test void bounded(){var d=new RendererLogic.DirtyTracker(16);for(int i=0;i<100;i++)d.mark(i,0,0,i,false);assertTrue(d.size()<=16);assertTrue(d.dropped()>0);}
}
