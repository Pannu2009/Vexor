package com.arzh.vexor.swiftdraw.injection.mixins.disable_error_checking;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.NativeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(value = GL11.class, remap = false)
public abstract class MixinGL11 {

    /** Error polling is a driver round-trip; skip it when opted in. */
    @NativeType("GLenum")
    @Overwrite
    public static int glGetError() {
        return SwiftDraw.config.experimental_disable_error_checking
            ? GL11C.GL_NO_ERROR
            : GL11C.glGetError();
    }
}
