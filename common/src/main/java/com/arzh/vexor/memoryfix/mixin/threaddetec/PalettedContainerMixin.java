package com.arzh.vexor.memoryfix.mixin.threaddetec;

import com.arzh.vexor.memoryfix.ducks.SmallThreadDetectable;
import com.arzh.vexor.memoryfix.util.SmallThreadingDetector;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PalettedContainer.class)
public class PalettedContainerMixin implements SmallThreadDetectable {
    @Shadow
    @Final
    @Mutable
    private ThreadingDetector threadingDetector;

    @Unique
    private byte memoryfix$threadingState = UNLOCKED;

    @Inject(
            method = {
                    "<init>(Lnet/minecraft/core/IdMap;Ljava/lang/Object;Lnet/minecraft/world/level/chunk/PalettedContainer$Strategy;)V",
                    "<init>(Lnet/minecraft/core/IdMap;Lnet/minecraft/world/level/chunk/PalettedContainer$Strategy;Lnet/minecraft/world/level/chunk/PalettedContainer$Data;)V",
                    "<init>(Lnet/minecraft/core/IdMap;Lnet/minecraft/world/level/chunk/PalettedContainer$Strategy;Lnet/minecraft/world/level/chunk/PalettedContainer$Configuration;Lnet/minecraft/util/BitStorage;Ljava/util/List;)V"
            },
            at = @At("TAIL")
    )
    public void redirectBuildThreadingDetector(CallbackInfo ci) {
        this.threadingDetector = null;
    }

    /**
     * @author MemoryFix
     * @reason Track threading state in one byte instead of a detector object.
     */
    @Overwrite
    public void acquire() {
        SmallThreadingDetector.acquire(this, "PalettedContainer");
    }

    /**
     * @author MemoryFix
     * @reason Track threading state in one byte instead of a detector object.
     */
    @Overwrite
    public void release() {
        SmallThreadingDetector.release(this);
    }

    @Override
    public byte memoryfix$getState() {
        return memoryfix$threadingState;
    }

    @Override
    public void memoryfix$setState(byte newState) {
        this.memoryfix$threadingState = newState;
    }
}
