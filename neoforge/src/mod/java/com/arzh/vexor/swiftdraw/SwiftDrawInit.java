package com.arzh.vexor.swiftdraw;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

/**
 * NeoForge entry hook. Intentionally empty: SwiftDraw wires itself in
 * through mixins and the lifecycle calls they make into
 * {@link SwiftDraw}; this exists so the mod constructor has a stable
 * call site.
 */
public final class SwiftDrawInit {

    private SwiftDrawInit() {
    }

    public static void init(IEventBus bus, ModContainer modContainer) {
    }
}
