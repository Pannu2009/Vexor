package com.arzh.vexor.leakseal;

import com.arzh.vexor.leakseal.fixes.ListenerCacheFix;
import com.arzh.vexor.leakseal.fixes.StaleDamageSourceFix;

/**
 * Entry point for Vexor's leak fixes. Constructing each fix registers its
 * event listener; the instances stay alive through the event bus.
 */
public final class LeakSealInit {

    private LeakSealInit() {
    }

    public static void init() {
        new StaleDamageSourceFix();
        new ListenerCacheFix();
    }
}
