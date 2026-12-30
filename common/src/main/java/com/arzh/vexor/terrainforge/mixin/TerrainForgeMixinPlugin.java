package com.arzh.vexor.terrainforge.mixin;

import com.arzh.vexor.terrainforge.compat.TickPresence;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public class TerrainForgeMixinPlugin implements IMixinConfigPlugin {
	private static final String PLAIN_FILL_MIXIN =
			"com.arzh.vexor.terrainforge.mixin.NoiseFillMixin";
	private static final String TICK_FILL_MIXIN =
			"com.arzh.vexor.terrainforge.mixin.compat.TickNoiseFillMixin";

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (PLAIN_FILL_MIXIN.equals(mixinClassName)) {
			return !TickPresence.tickFamilyPresent();
		}
		if (TICK_FILL_MIXIN.equals(mixinClassName)) {
			return TickPresence.tickFamilyPresent();
		}
		return true;
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName,
			IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName,
			IMixinInfo mixinInfo) {
	}
}
