package com.arzh.vexor.swiftdraw.feature.map_atlas_generation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * One shared atlas texture holding many filled maps, so rendering a
 * wall of maps binds a single texture. Slots are handed out row-major;
 * a slot is identified by a packed int (atlas id, slot x, slot y).
 */
public class MapAtlasTexture implements AutoCloseable {

    public static final int ATLAS_SIZE = 4096;
    public static final int MAP_SIZE = 128;
    public static final int MAPS_PER_ROW = ATLAS_SIZE / MAP_SIZE;
    public static final int MAPS_PER_ATLAS = MAPS_PER_ROW * MAPS_PER_ROW;

    private final int id;
    private final ResourceLocation identifier;
    private final DynamicTexture texture;
    private int allocated;

    public MapAtlasTexture(int id) {
        this.id = id;
        this.identifier = ResourceLocation.fromNamespaceAndPath("swiftdraw", "map_atlas/" + id);
        this.texture = new DynamicTexture(ATLAS_SIZE, ATLAS_SIZE, true);
        Minecraft.getInstance().getTextureManager().register(identifier, texture);
    }

    /** Next free slot packed as {@code (id << 16) | (x << 8) | y}, or -1 when full. */
    public int getNextMapLocation() {
        if (allocated >= MAPS_PER_ATLAS) {
            return -1;
        }
        int slotX = allocated % MAPS_PER_ROW;
        int slotY = allocated / MAPS_PER_ROW;
        allocated++;
        return (id << 16) | (slotX << 8) | slotY;
    }

    public int getId() {
        return id;
    }

    public ResourceLocation getIdentifier() {
        return identifier;
    }

    public DynamicTexture getTexture() {
        return texture;
    }

    @Override
    public void close() {
        texture.close();
        Minecraft.getInstance().getTextureManager().release(identifier);
    }
}
