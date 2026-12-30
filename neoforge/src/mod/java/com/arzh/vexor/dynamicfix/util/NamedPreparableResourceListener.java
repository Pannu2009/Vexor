package com.arzh.vexor.dynamicfix.util;

import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Delegating reload listener whose name also identifies the delegate's class. */
public class NamedPreparableResourceListener implements PreparableReloadListener {
    private final PreparableReloadListener delegate;

    public NamedPreparableResourceListener(PreparableReloadListener delegate) {
        this.delegate = delegate;
    }

    @Override
    public CompletableFuture<Void> reload(PreparationBarrier stage, ResourceManager resourceManager,
                                          ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler,
                                          Executor backgroundExecutor, Executor gameExecutor) {
        return delegate.reload(stage, resourceManager, preparationsProfiler,
                reloadProfiler, backgroundExecutor, gameExecutor);
    }

    @Override
    public String getName() {
        return delegate.getName() + " [" + delegate.getClass().getName() + "]";
    }
}
