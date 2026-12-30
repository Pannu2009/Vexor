package com.arzh.vexor.swiftdraw.feature.sign_text_buffering;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11C;

/**
 * Off-screen atlas that sign text is rendered into once and then drawn
 * from as a plain textured quad. Space is managed by a binary-split
 * slot allocator: each allocation carves an exactly-sized rectangle out
 * of a free node, splitting along the axis with more leftover.
 */
public class SignAtlasFramebuffer extends RenderTarget implements AutoCloseable {

    public static final int ATLAS_SIZE = 4096;

    private final ResourceLocation textureId;
    private final Slot rootSlot;

    public SignAtlasFramebuffer() {
        super(false);
        resize(ATLAS_SIZE, ATLAS_SIZE, Minecraft.ON_OSX);
        bindMainTarget();
        this.textureId = ResourceLocation.fromNamespaceAndPath("swiftdraw", "sign_atlas/" + colorTextureId);
        Minecraft.getInstance().getTextureManager().register(textureId, new AtlasTexture());
        this.rootSlot = new Slot(null, 0, 0, ATLAS_SIZE, ATLAS_SIZE);
    }

    /** Allocates an exactly-sized slot, or returns null when none fits. */
    public Slot findSlot(int width, int height) {
        return rootSlot.allocate(width, height);
    }

    /** Clears the whole atlas and resets the allocator to a single free slot. */
    public void clear() {
        clear(Minecraft.ON_OSX);
        bindMainTarget();
        rootSlot.subSlot1 = null;
        rootSlot.subSlot2 = null;
        rootSlot.occupied = false;
    }

    public ResourceLocation getTextureId() {
        return textureId;
    }

    @Override
    public void close() {
        destroyBuffers();
        bindMainTarget();
    }

    private static void bindMainTarget() {
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    /** Clears just one rectangle of the atlas (GL y is flipped). */
    private void clearRegion(Slot slot) {
        GL11C.glScissor(slot.x, ATLAS_SIZE - slot.y - slot.height, slot.width, slot.height);
        GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        clear(Minecraft.ON_OSX);
        GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        bindMainTarget();
    }

    /** One node of the split tree; leaves are either free or occupied. */
    public class Slot {

        public final int x;
        public final int y;
        public final int width;
        public final int height;
        public final Slot parentSlot;
        public Slot subSlot1;
        public Slot subSlot2;
        public boolean occupied;

        public Slot(Slot parentSlot, int x, int y, int width, int height) {
            this.parentSlot = parentSlot;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        private boolean isSplit() {
            return subSlot1 != null && subSlot2 != null;
        }

        Slot allocate(int wantWidth, int wantHeight) {
            if (isSplit()) {
                Slot found = subSlot1.allocate(wantWidth, wantHeight);
                return found != null ? found : subSlot2.allocate(wantWidth, wantHeight);
            }
            if (occupied || wantWidth > width || wantHeight > height) {
                return null;
            }
            if (wantWidth == width && wantHeight == height) {
                occupied = true;
                return this;
            }
            split(wantWidth, wantHeight);
            return subSlot1.allocate(wantWidth, wantHeight);
        }

        /** Carves this node so the first child can hold the request exactly in one axis. */
        private void split(int wantWidth, int wantHeight) {
            int leftoverWidth = width - wantWidth;
            int leftoverHeight = height - wantHeight;
            if (leftoverWidth > leftoverHeight) {
                subSlot1 = new Slot(this, x, y, wantWidth, height);
                subSlot2 = new Slot(this, x + wantWidth, y, leftoverWidth, height);
            } else {
                subSlot1 = new Slot(this, x, y, width, wantHeight);
                subSlot2 = new Slot(this, x, y + wantHeight, width, leftoverHeight);
            }
        }

        /** Frees an occupied leaf, coalesces empty ancestors, clears its pixels. */
        public void markFree() {
            if (isSplit()) {
                throw new UnsupportedOperationException("Cannot free a slot that has sub-slots");
            }
            if (!occupied) {
                throw new UnsupportedOperationException("Cannot free a slot that is not occupied");
            }
            occupied = false;
            coalesceAncestors();
            clearRegion(this);
        }

        private void coalesceAncestors() {
            for (Slot node = parentSlot; node != null; node = node.parentSlot) {
                if (node.isSplit() && !node.subSlot1.hasOccupied() && !node.subSlot2.hasOccupied()) {
                    node.subSlot1 = null;
                    node.subSlot2 = null;
                }
            }
        }

        private boolean hasOccupied() {
            if (occupied) {
                return true;
            }
            return isSplit() && (subSlot1.hasOccupied() || subSlot2.hasOccupied());
        }
    }

    /** Texture handle exposing the framebuffer colour attachment to the texture manager. */
    private class AtlasTexture extends AbstractTexture {

        @Override
        public void load(ResourceManager manager) {
        }

        @Override
        public void releaseId() {
        }

        @Override
        public int getId() {
            return colorTextureId;
        }
    }
}
