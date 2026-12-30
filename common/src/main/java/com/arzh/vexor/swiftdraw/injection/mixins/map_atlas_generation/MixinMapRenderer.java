package com.arzh.vexor.swiftdraw.injection.mixins.map_atlas_generation;

import com.arzh.vexor.swiftdraw.feature.map_atlas_generation.MapAtlasTexture;
import com.arzh.vexor.swiftdraw.injection.interfaces.MapRenderAccess;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.gui.MapRenderer;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Owns the map atlases: every map id is assigned a slot in some atlas
 * before its texture instance is created, so many maps share one texture.
 */
@Mixin(MapRenderer.class)
public abstract class MixinMapRenderer implements MapRenderAccess {

    @Unique
    private final Int2ObjectMap<MapAtlasTexture> swiftdraw$atlases = new Int2ObjectOpenHashMap<>();

    @Unique
    private final Int2IntMap swiftdraw$slotByMapId = new Int2IntOpenHashMap();

    @Inject(method = "getOrCreateMapInstance", at = @At("HEAD"))
    private void swiftdraw$assignSlot(MapId mapId, MapItemSavedData data, CallbackInfoReturnable<MapRenderer.MapInstance> cir) {
        this.swiftdraw$slotByMapId.computeIfAbsent(mapId.id(), id -> this.swiftdraw$findOrOpenSlot());
    }

    @Unique
    private int swiftdraw$findOrOpenSlot() {
        for (MapAtlasTexture atlas : this.swiftdraw$atlases.values()) {
            int slot = atlas.getNextMapLocation();
            if (slot != -1) {
                return slot;
            }
        }
        MapAtlasTexture fresh = new MapAtlasTexture(this.swiftdraw$atlases.size());
        this.swiftdraw$atlases.put(fresh.getId(), fresh);
        return fresh.getNextMapLocation();
    }

    @Inject(method = "resetData", at = @At("RETURN"))
    private void swiftdraw$closeAtlases(CallbackInfo ci) {
        this.swiftdraw$atlases.values().forEach(MapAtlasTexture::close);
        this.swiftdraw$atlases.clear();
        this.swiftdraw$slotByMapId.clear();
    }

    @Override
    public MapAtlasTexture swiftdraw$getMapAtlasTexture(int atlasId) {
        return this.swiftdraw$atlases.get(atlasId);
    }

    @Override
    public int swiftdraw$getAtlasMapping(int mapId) {
        return this.swiftdraw$slotByMapId.getOrDefault(mapId, -1);
    }
}
