package com.arzh.vexor.dynamicfix.common.mixin.perf.memoize_creative_tab_build;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Rebuilding a creative tab is skipped while its display parameters are
 * unchanged. One wrinkle: a non-category tab (search, inventory) built before
 * the category tabs it draws from would stay broken, so once a category tab
 * rebuilds after that happened, every non-category tab is forced to rebuild.
 */
@Mixin(CreativeModeTab.class)
public abstract class CreativeModeTabMixin {
    @Shadow
    public abstract CreativeModeTab.Type getType();

    @Unique
    private CreativeModeTab.ItemDisplayParameters dynamicfix$builtWith;

    @Unique
    private static boolean dynamicfix$nonCategoryBuiltEarly;

    @WrapMethod(method = "buildContents")
    private synchronized void dynamicfix$buildIfStale(
            CreativeModeTab.ItemDisplayParameters parameters, Operation<Void> original) {
        synchronized (CreativeModeTab.class) {
            CreativeModeTab.ItemDisplayParameters previous = this.dynamicfix$builtWith;
            boolean stale = previous == null || previous.needsUpdate(
                    parameters.enabledFeatures(), parameters.hasPermissions(), parameters.holders());
            if (stale) {
                original.call(parameters);
                if (getType() == CreativeModeTab.Type.CATEGORY) {
                    if (dynamicfix$nonCategoryBuiltEarly) {
                        for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                            if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
                                ((CreativeModeTabMixin) (Object) tab).dynamicfix$builtWith = null;
                            }
                        }
                        dynamicfix$nonCategoryBuiltEarly = false;
                    }
                } else {
                    dynamicfix$nonCategoryBuiltEarly = true;
                }
            }
            this.dynamicfix$builtWith = parameters;
        }
    }
}
