package com.arzh.vexor.dynamicfix.duck;

import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;

import java.util.concurrent.locks.ReentrantLock;

/** Extra surface the lazy model bakery exposes to the rest of the mod. */
public interface IExtendedModelBakery {
    /** Periodic cache maintenance, called once per client tick. */
    void dynamicfix$tick();

    /** Marks startup loading done, enabling the periodic maintenance. */
    void dynamicfix$finishLoading();

    /** Loads (or returns the cached) unbaked model for a location on demand. */
    UnbakedModel dynamicfix$loadUnbakedModelDynamic(ModelResourceLocation location);

    UnbakedModel dynamicfix$getMissingModel();

    /** The lock serialising all lazy model work. */
    ReentrantLock dynamicfix$getLock();
}
