package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_languages;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Exposes the language entry map so it can be swapped for a lazy variant. */
@Mixin(ClientLanguage.class)
@ClientOnlyMixin
public interface ClientLanguageAccessor {

    @Accessor
    Map<String, String> getStorage();
}
