package com.arzh.vexor.chronicx;
import com.arzh.vexor.chronicx.host.core.HostConfig;
import com.arzh.vexor.chronicx.host.core.HostMode;
public final class ChronicXInit {
    private static volatile boolean observeOnly = true;
    private ChronicXInit() {}
    public static void init() {
        HostConfig config = HostConfig.defaults();
        observeOnly = config.mode() != HostMode.SUPPRESS;
    }
    public static boolean isObserveOnly() { return observeOnly; }
}
