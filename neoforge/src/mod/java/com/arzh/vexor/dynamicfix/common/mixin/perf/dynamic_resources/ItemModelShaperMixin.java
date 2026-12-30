package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.dynamicresources.DynamicModelCache;
import com.arzh.vexor.dynamicfix.dynamicresources.ModelLocationCache;
import com.arzh.vexor.dynamicfix.util.DynamicInt2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.ItemModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item models resolve lazily through a per-item cache. Explicit registrations
 * are remembered separately; unregistered items fall back to the generated
 * inventory location. The id-indexed vanilla cache becomes a computing map.
 */
@Mixin(ItemModelShaper.class)
@ClientOnlyMixin
public abstract class ItemModelShaperMixin {
    @Shadow
    public abstract ModelManager getModelManager();

    @Shadow
    @Final
    @Mutable
    private Int2ObjectMap<BakedModel> shapesCache;

    /** Marks "no explicit registration" without a second containsKey lookup. */
    @Unique
    private static final ModelResourceLocation dynamicfix$UNREGISTERED =
            new ModelResourceLocation(
                    ResourceLocation.fromNamespaceAndPath("dynamicfix", "sentinel"), "sentinel");

    @Unique
    private Map<Item, ModelResourceLocation> dynamicfix$registeredLocations;

    @Unique
    private final DynamicModelCache<Item> dynamicfix$modelsByItem =
            new DynamicModelCache<>(key -> dynamicfix$loadModel((Item) key), true);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$installLazyCaches(CallbackInfo ci) {
        this.dynamicfix$registeredLocations = new HashMap<>();
        this.shapesCache = new DynamicInt2ObjectMap<>(
                index -> getModelManager().getModel(ModelLocationCache.get(Item.byId(index))));
    }

    @Unique
    private ModelResourceLocation dynamicfix$locationFor(Item item) {
        ModelResourceLocation registered =
                this.dynamicfix$registeredLocations.getOrDefault(item, dynamicfix$UNREGISTERED);
        return registered == dynamicfix$UNREGISTERED ? ModelLocationCache.get(item) : registered;
    }

    @Unique
    private BakedModel dynamicfix$loadModel(Item item) {
        ModelResourceLocation location = dynamicfix$locationFor(item);
        return location == null ? null : getModelManager().getModel(location);
    }

    /**
     * @author Vexor DynamicFix
     * @reason Resolve through the lazy per-item cache.
     */
    @Overwrite
    public BakedModel getItemModel(Item item) {
        return this.dynamicfix$modelsByItem.get(item);
    }

    /**
     * @author Vexor DynamicFix
     * @reason Record the override; baking happens on first use.
     */
    @Overwrite
    public void register(Item item, ModelResourceLocation location) {
        this.dynamicfix$registeredLocations.put(item, location);
    }

    /**
     * @author Vexor DynamicFix
     * @reason Dropping the cache is enough; models re-resolve on demand.
     */
    @Overwrite
    public void rebuildCache() {
        this.dynamicfix$modelsByItem.clear();
    }
}
