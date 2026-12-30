package com.arzh.vexor.dynamicfix.common.mixin.bugfix.entity_pose_stack;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Deque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@ClientOnlyMixin
@Mixin(PoseStack.class)
public interface PoseStackAccessor {
    @Accessor("poseStack")
    Deque<PoseStack.Pose> getPoseStack();
}
