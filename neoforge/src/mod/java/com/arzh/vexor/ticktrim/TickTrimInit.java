package com.arzh.vexor.ticktrim;

import net.neoforged.neoforge.common.NeoForge;

public final class TickTrimInit {

    private TickTrimInit() {
    }

    public static void init() {
        TickTrim.installChunkSource(new NeoForgeChunkSource());
        NeoForge.EVENT_BUS.register(new CommandRegistration());
    }
}
