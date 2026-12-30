package com.arzh.vexor.terrainforge.mixin;

import net.minecraft.core.QuartPos;
import net.minecraft.world.level.levelgen.NoiseSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NoiseSettings.class)
public abstract class NoiseSettingsMixin {
	@Unique
	private int terrainforge$cellWidth;
	@Unique
	private int terrainforge$cellHeight;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void terrainforge$cacheCellSize(int minimumY, int height, int noiseSizeHorizontal,
			int noiseSizeVertical, CallbackInfo ci) {
		this.terrainforge$cellWidth = QuartPos.toBlock(noiseSizeHorizontal);
		this.terrainforge$cellHeight = QuartPos.toBlock(noiseSizeVertical);
	}

	@Inject(method = "getCellWidth", at = @At("HEAD"), cancellable = true)
	private void terrainforge$cachedCellWidth(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(this.terrainforge$cellWidth);
	}

	@Inject(method = "getCellHeight", at = @At("HEAD"), cancellable = true)
	private void terrainforge$cachedCellHeight(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(this.terrainforge$cellHeight);
	}
}
