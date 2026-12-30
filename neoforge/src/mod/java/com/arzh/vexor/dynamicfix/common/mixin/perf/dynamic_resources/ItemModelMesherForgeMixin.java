package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_resources;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.dynamicresources.DynamicModelCache;
import com.arzh.vexor.dynamicfix.dynamicresources.ModelLocationCache;
import com.arzh.vexor.dynamicfix.util.ItemMesherMap;
import net.minecraft.client.renderer.ItemModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.model.RegistryAwareItemModelShaper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/**
 * Item models are resolved on demand: explicit registrations are kept in a
 * small override table, everything else derives its location from the item
 * through the location cache, and baked models sit in a bounded cache.
 * The exposed locations map is a live view over that resolution, because
 * other mods read item locations through it.
 */
@Mixin(RegistryAwareItemModelShaper.class)
@ClientOnlyMixin
public abstract class ItemModelMesherForgeMixin extends ItemModelShaper {
    @Unique
    private static final ModelResourceLocation NO_OVERRIDE =
            new ModelResourceLocation(ResourceLocation.fromNamespaceAndPath("dynamicfix", "sentinel"), "sentinel");

    @Shadow(remap = false)
    @Final
    @Mutable
    private Map<Item, ModelResourceLocation> locations;

    @Unique
    private Map<Item, ModelResourceLocation> dynamicfix$overrides;

    @Unique
    private final DynamicModelCache<Item> dynamicfix$bakedCache =
            new DynamicModelCache<>(key -> dynamicfix$bakeFor((Item) key), true);

    public ItemModelMesherForgeMixin(ModelManager modelManager) {
        super(modelManager);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$installLiveLocationView(CallbackInfo ci) {
        dynamicfix$overrides = new HashMap<>();
        locations = new ItemMesherMap<>(this::dynamicfix$locationOf);
    }

    @Unique
    private ModelResourceLocation dynamicfix$locationOf(Item item) {
        ModelResourceLocation registered = dynamicfix$overrides.getOrDefault(item, NO_OVERRIDE);
        return registered == NO_OVERRIDE ? ModelLocationCache.get(item) : registered;
    }

    @Unique
    private BakedModel dynamicfix$bakeFor(Item item) {
        ModelResourceLocation location = dynamicfix$locationOf(item);
        return location == null ? null : getModelManager().getModel(location);
    }

    @Overwrite
    @Override
    public BakedModel getItemModel(Item item) {
        return dynamicfix$bakedCache.get(item);
    }

    @Overwrite
    @Override
    public void register(Item item, ModelResourceLocation location) {
        dynamicfix$overrides.put(item, location);
    }

    @Overwrite
    @Override
    public void rebuildCache() {
        dynamicfix$bakedCache.clear();
    }
}
