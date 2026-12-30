package com.arzh.vexor.memoryfix.mixin.threaddetec;

import com.arzh.vexor.memoryfix.mixin.config.MemoryFixConfig;
import com.arzh.vexor.memoryfix.mixin.config.MemoryFixMixinConfig;

public class Config extends MemoryFixMixinConfig {
    public Config() {
        super(MemoryFixConfig.THREADING_DETECTOR, TickSupportState.INCOMPATIBLE, true);
    }
}
