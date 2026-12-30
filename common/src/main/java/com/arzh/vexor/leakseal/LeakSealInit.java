package com.arzh.vexor.leakseal;

import com.arzh.vexor.leakseal.fixes.ListenerCacheFix;
import com.arzh.vexor.leakseal.fixes.StaleDamageSourceFix;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Entry point for Vexor's leak fixes. Constructing each fix registers its
 * event listener; the instances stay alive through the event bus.
 *
 * <p>Idempotent and fail-open: a second {@link #init()} call registers
 * nothing (duplicate bus listeners would retain duplicate fix instances
 * and repeat their work forever), and one fix failing to construct does
 * not stop the other or take boot down with it.
 */
public final class LeakSealInit {

    private static final Logger LOGGER = LogManager.getLogger("Vexor-LeakSeal");
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean();

    private LeakSealInit() {
    }

    public static void init() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        try {
            new StaleDamageSourceFix();
        } catch (Throwable failure) {
            LOGGER.error("Stale damage-source fix failed to start, "
                    + "continuing without it", failure);
        }
        try {
            new ListenerCacheFix();
        } catch (Throwable failure) {
            LOGGER.error("Listener cache fix failed to start, "
                    + "continuing without it", failure);
        }
    }
}
