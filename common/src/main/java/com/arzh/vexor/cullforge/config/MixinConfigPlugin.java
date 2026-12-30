package com.arzh.vexor.cullforge.config;

import com.arzh.vexor.debugmodule.SafeMode;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public class MixinConfigPlugin implements IMixinConfigPlugin {
    private static final String[] CLOUD_MOD_IDS = {"cullclouds", "extended-clouds", "extendedclouds"};

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (SafeMode.isEnabled()) {
            return false;
        }
        if (!mixinClassName.endsWith(".LevelRenderer_cloudsMixin")) {
            return true;
        }
        LoadingModList mods = LoadingModList.get();
        if (mods == null) {
            return true;
        }
        for (String modId : CLOUD_MOD_IDS) {
            if (mods.getModFileById(modId) != null) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
