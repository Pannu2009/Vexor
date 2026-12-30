package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_languages;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.arzh.vexor.dynamicfix.dynamiclanguages.DynamicLanguageMap;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Freeze the lazily-built language map before a reload replaces it. */
@Mixin(ReloadableResourceManager.class)
@ClientOnlyMixin
public class ReloadableResourceManagerMixin {
    @Inject(method = "createReload", at = @At("HEAD"))
    private void dynamicfix$freezeLanguage(CallbackInfoReturnable<ReloadInstance> callback) {
        boolean isClientManager = (Object) this == Minecraft.getInstance().getResourceManager();
        if (isClientManager
                && Language.getInstance() instanceof ClientLanguageAccessor accessor
                && accessor.getStorage() instanceof DynamicLanguageMap lazyMap) {
            lazyMap.materialize();
        }
    }
}
