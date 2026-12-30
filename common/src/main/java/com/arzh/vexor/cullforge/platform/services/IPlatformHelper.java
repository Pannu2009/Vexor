package com.arzh.vexor.cullforge.platform.services;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public interface IPlatformHelper {
    String getPlatformName();

    boolean isModLoaded(String modId);

    boolean isDevelopmentEnvironment();

    String getModName(String modId);

    List<BakedQuad> getQuads(BakedModel model, BlockState state, Direction side, RandomSource random,
                             BlockGetter world, BlockPos pos);
}
