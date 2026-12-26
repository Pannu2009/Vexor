package com.arzh.vexor;
import com.arzh.vexor.feature.adaptive.*;
import com.arzh.vexor.feature.memory.*;
import com.arzh.vexor.feature.recipe.RecipeCacheLogic;
import com.arzh.vexor.feature.tick.TickSkipLogic;
import com.arzh.vexor.feature.visual.*;
import com.arzh.vexor.feature.world.SpawnChunkLogic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class M4LogicTest {
 @Test void recipeCache(){var c=new RecipeCacheLogic<String,String>(2);c.put("a","1");assertEquals("1",c.get("a"));c.bumpGeneration();assertNull(c.get("a"));}
 @Test void dedup(){var d=new MemoryDedupLogic(4,10);assertSame(d.intern(new String("x")),d.intern("x"));}
 @Test void particle(){assertTrue(ParticleCapLogic.shouldSpawn(0,10));assertFalse(ParticleCapLogic.shouldSpawn(10,10));}
 @Test void fogFailOpen(){assertFalse(FogLogic.decide(FogLogic.Quality.VANILLA,10,20,128).override());}
 @Test void tickDefaultOff(){assertFalse(TickSkipLogic.shouldSkip(TickSkipLogic.Config.defaults(),10000,1,0,0,0,false,false));}
 @Test void spawnDefaultOff(){assertEquals(SpawnChunkLogic.Decision.KEEP_VANILLA,SpawnChunkLogic.decide(SpawnChunkLogic.Policy.defaults(),true,true,false,false));}
 @Test void adaptive(){assertNotNull(AdaptiveLogic.evaluate(2,2048,1024,50).tier());}
 @Test void preset(){assertEquals(48,PresetLogic.BEST_FPS.entityDrawDistanceBlocks());}
}
