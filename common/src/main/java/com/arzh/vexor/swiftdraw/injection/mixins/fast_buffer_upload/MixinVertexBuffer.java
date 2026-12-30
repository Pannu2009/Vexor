package com.arzh.vexor.swiftdraw.injection.mixins.fast_buffer_upload;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import org.lwjgl.opengl.GL15C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.ByteBuffer;

/**
 * Re-uploading a whole GL buffer reallocates it. When the new data fits
 * in the allocation we already made, write it in place instead.
 */
@Mixin(value = VertexBuffer.class, priority = 500)
public abstract class MixinVertexBuffer {

    @Unique
    private int swiftdraw$vertexCapacity;

    @Unique
    private int swiftdraw$indexCapacity;

    @Redirect(method = "uploadVertexBuffer", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;glBufferData(ILjava/nio/ByteBuffer;I)V"))
    private void swiftdraw$uploadVertices(int target, ByteBuffer data, int usage) {
        this.swiftdraw$vertexCapacity = this.swiftdraw$upload(target, data, usage, this.swiftdraw$vertexCapacity);
    }

    @Redirect(method = {"uploadIndexBuffer(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder$Result;)V", "uploadIndexBuffer(Lcom/mojang/blaze3d/vertex/MeshData$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/systems/RenderSystem$AutoStorageIndexBuffer;"}, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;glBufferData(ILjava/nio/ByteBuffer;I)V"))
    private void swiftdraw$uploadIndices(int target, ByteBuffer data, int usage) {
        this.swiftdraw$indexCapacity = this.swiftdraw$upload(target, data, usage, this.swiftdraw$indexCapacity);
    }

    /** Returns the capacity to remember for this buffer kind. */
    @Unique
    private int swiftdraw$upload(int target, ByteBuffer data, int usage, int knownCapacity) {
        int size = data.remaining();
        boolean mustReallocate = !SwiftDraw.runtimeConfig.fast_buffer_upload
            || usage == GL15C.GL_STATIC_DRAW
            || size > knownCapacity;
        if (mustReallocate) {
            RenderSystem.glBufferData(target, data, usage);
            return size;
        }
        GL15C.glBufferSubData(target, 0, data);
        return knownCapacity;
    }
}
