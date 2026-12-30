package com.arzh.vexor.debugmodule;

import com.arzh.vexor.chronictick.config.ChronicTickOptions;
import com.arzh.vexor.chronictick.mixin.MixinGate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Safe-mode parsing plus the ChronicTick gate's fail-open contract.
 * The JVM property itself is read once at class load, so these tests
 * cover the parser and the non-safe-mode gate paths; the safe-mode
 * branch in each plugin is a single early return on SafeMode.isEnabled().
 */
class SafeModeTest {

    @Test
    void onlyExplicitTrueEnablesSafeMode() {
        assertTrue(SafeMode.parse("true"));
        assertTrue(SafeMode.parse(" TRUE "));
        assertFalse(SafeMode.parse(null));
        assertFalse(SafeMode.parse(""));
        assertFalse(SafeMode.parse("false"));
        assertFalse(SafeMode.parse("1"));
        assertFalse(SafeMode.parse("yes"));
    }

    @Test
    void chronicTickGateFailsOpenWithoutOptions() {
        // Unknown options must not strip mixins (unless safe mode is on,
        // which it is not in the test JVM).
        assertFalse(SafeMode.isEnabled());
        assertTrue(MixinGate.shouldApply(null,
                "com.arzh.vexor.chronictick.mixin.world.SomeMixin"));
    }

    @Test
    void chronicTickGateHonoursMasterSwitch() {
        ChronicTickOptions off = ChronicTickOptions.defaults().toBuilder()
                .enabled(false).build();
        assertFalse(MixinGate.shouldApply(off,
                "com.arzh.vexor.chronictick.mixin.world.SomeMixin"));
        assertTrue(MixinGate.shouldApply(ChronicTickOptions.defaults(),
                "com.arzh.vexor.chronictick.mixin.unrecognised.SomeMixin"));
    }
}
