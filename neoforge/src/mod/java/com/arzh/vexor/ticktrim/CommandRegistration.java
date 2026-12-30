package com.arzh.vexor.ticktrim;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public class CommandRegistration {

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        TickTrimCommands.register(event.getDispatcher());
    }
}
