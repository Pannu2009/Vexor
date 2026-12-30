package com.arzh.vexor.memoryfix.mixin.blockstatecache;

import com.arzh.vexor.memoryfix.mixin.config.MemoryFixConfig;
import com.arzh.vexor.memoryfix.mixin.config.MemoryFixMixinConfig;

public class Config extends MemoryFixMixinConfig {
    public Config() {
        super(MemoryFixConfig.DEDUP_BLOCKSTATE_CACHE);
    }
}
