package com.arzh.vexor.orbmerge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.ExperienceOrb;

@Mixin(ExperienceOrb.class)
public interface OrbFieldsAccess {

    @Accessor("age")
    int orbmerge$age();

    @Accessor("age")
    void orbmerge$setAge(int age);

    @Accessor("count")
    void orbmerge$setCount(int count);
}
