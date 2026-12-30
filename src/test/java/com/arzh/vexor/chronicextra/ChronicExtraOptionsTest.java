package com.arzh.vexor.chronicextra;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChronicExtraOptionsTest {
    @Test void defaultsSuppressAndClamps() {
        ChronicExtraOptions o = ChronicExtraOptions.defaults();
        assertEquals("suppress", o.chronicx.mode);
        o.chronicx.workerThreads = 99;
        o.chronicx.uploadBudgetMs = 99;
        o.performance.entityRenderDistance = -5;
        o.overlay.corner = null;
        o.sanitize();
        assertEquals(8, o.chronicx.workerThreads);
        assertEquals(16, o.chronicx.uploadBudgetMs);
        assertEquals(0, o.performance.entityRenderDistance);
        assertNotNull(o.overlay.corner);
    }
    @Test void staleCountsDrawable() {
        assertTrue(com.arzh.vexor.chronicx.host.core.SectionState.STALE.drawableOrEmpty());
    }
}
