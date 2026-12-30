package com.arzh.vexor.chroniccore;

import com.arzh.vexor.chroniccache.WeightedCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lifecycle regression tests for the Chronic suite's static init/shutdown.
 * Pure Java (no Minecraft runtime): init only starts the observe-only brain
 * on its daemon sampler thread. Static state is shut down around every test
 * so no sampler or half-initialised suite leaks into other test classes.
 */
@Timeout(30)
class ChronicSuiteInitTest {

    @BeforeEach
    void resetSuite() {
        ChronicSuiteInit.shutdown();
    }

    @AfterEach
    void stopSuite() {
        ChronicSuiteInit.shutdown();
    }

    @Test
    void shutdownBeforeInitIsNoOpAndAccessorsAreNull() {
        assertDoesNotThrow(ChronicSuiteInit::shutdown);
        assertDoesNotThrow(ChronicSuiteInit::shutdown);
        assertDoesNotThrow(ChronicSuiteInit::onLevelUnload);
        assertNull(ChronicSuiteInit.brain());
        assertNull(ChronicSuiteInit.caches());
        assertNull(ChronicSuiteInit.store());
        assertNull(ChronicSuiteInit.loader());
        assertNull(ChronicSuiteInit.stream());
    }

    @Test
    void initIsIdempotentAndPublishesAllComponents() {
        ChronicSuiteInit.init();
        var brain = ChronicSuiteInit.brain();
        var caches = ChronicSuiteInit.caches();
        var store = ChronicSuiteInit.store();
        var loader = ChronicSuiteInit.loader();
        var stream = ChronicSuiteInit.stream();
        assertNotNull(brain);
        assertNotNull(caches);
        assertNotNull(store);
        assertNotNull(loader);
        assertNotNull(stream);
        assertTrue(brain.isRunning(), "brain should be started by init");

        // Registering into the published registry must survive a second
        // init: a rebuild would silently drop every registered cache.
        caches.register(WeightedCache.<String, String>entryCounted("probe", 4));

        ChronicSuiteInit.init();
        assertSame(brain, ChronicSuiteInit.brain());
        assertSame(caches, ChronicSuiteInit.caches());
        assertSame(store, ChronicSuiteInit.store());
        assertSame(loader, ChronicSuiteInit.loader());
        assertSame(stream, ChronicSuiteInit.stream());
        assertEquals(List.of("probe"), ChronicSuiteInit.caches().names());
    }

    @Test
    void shutdownIsIdempotentClearsAccessorsAndStopsBrain() {
        ChronicSuiteInit.init();
        var brain = ChronicSuiteInit.brain();
        assertNotNull(brain);

        ChronicSuiteInit.shutdown();
        assertFalse(brain.isRunning(), "shutdown should stop the brain");
        assertNull(ChronicSuiteInit.brain());
        assertNull(ChronicSuiteInit.caches());
        assertNull(ChronicSuiteInit.store());
        assertNull(ChronicSuiteInit.loader());
        assertNull(ChronicSuiteInit.stream());

        assertDoesNotThrow(ChronicSuiteInit::shutdown);
        assertDoesNotThrow(ChronicSuiteInit::onLevelUnload);
        assertNull(ChronicSuiteInit.brain());
    }

    @Test
    void reinitAfterShutdownCreatesFreshComponents() {
        ChronicSuiteInit.init();
        var firstBrain = ChronicSuiteInit.brain();
        var firstCaches = ChronicSuiteInit.caches();
        var firstStore = ChronicSuiteInit.store();
        var firstLoader = ChronicSuiteInit.loader();
        var firstStream = ChronicSuiteInit.stream();
        ChronicSuiteInit.shutdown();

        ChronicSuiteInit.init();
        assertNotNull(ChronicSuiteInit.brain());
        assertNotSame(firstBrain, ChronicSuiteInit.brain());
        assertNotSame(firstCaches, ChronicSuiteInit.caches());
        assertNotSame(firstStore, ChronicSuiteInit.store());
        assertNotSame(firstLoader, ChronicSuiteInit.loader());
        assertNotSame(firstStream, ChronicSuiteInit.stream());
        assertTrue(ChronicSuiteInit.brain().isRunning());
        assertTrue(ChronicSuiteInit.caches().names().isEmpty(),
                "fresh registry starts empty, no state carried over");
    }

    @Test
    void concurrentInitPublishesOneSuite() throws Exception {
        int threads = 8;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    ChronicSuiteInit.init();
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) f.get(20, TimeUnit.SECONDS);

            var brain = ChronicSuiteInit.brain();
            assertNotNull(brain);
            assertTrue(brain.isRunning());
            // A further init from this thread still sees the same suite.
            ChronicSuiteInit.init();
            assertSame(brain, ChronicSuiteInit.brain());
        } finally {
            pool.shutdownNow();
        }
    }
}
