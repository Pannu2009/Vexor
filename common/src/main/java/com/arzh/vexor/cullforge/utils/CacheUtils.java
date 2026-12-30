package com.arzh.vexor.cullforge.utils;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.model.BakedOpacity;
import com.arzh.vexor.cullforge.mixin.accessors.BlockModelShaperAccessor;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

public class CacheUtils {
    public static void resetAllCache() {
        if (CompatUtils.IS_DYNAMICFIX_LOADED) {
            return;
        }
        Map<BlockState, BakedModel> models =
                ((BlockModelShaperAccessor) CullForge.blockRenderManager.getBlockModelShaper()).getModels();
        models.forEach((state, model) -> ((BakedOpacity) model).cullforge$resetTranslucencyCache(state));
        CullForge.LOGGER.info(models.size() + " cache(s) where cleared!");
    }
}
