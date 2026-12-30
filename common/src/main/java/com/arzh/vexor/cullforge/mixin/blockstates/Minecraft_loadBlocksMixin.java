package com.arzh.vexor.cullforge.mixin.blockstates;

import com.arzh.vexor.cullforge.CullForge;
import com.arzh.vexor.cullforge.api.block.BlockCulling;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(Minecraft.class)
public class Minecraft_loadBlocksMixin {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void cullforge$seedBlockCullingFlags(GameConfig args, CallbackInfo ci) {
        for (Block block : BuiltInRegistries.BLOCK) {
            String namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
            boolean allowed = CullForge.CONFIG.modCompatibility.putIfAbsent(
                    namespace, CullForge.CONFIG.useOnModdedBlocksByDefault);
            ((BlockCulling) block).cullforge$setCanCull(allowed);
        }

        for (String blockId : CullForge.CONFIG.dontCull) {
            Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(blockId));
            if (found.isEmpty()) {
                CullForge.LOGGER.warn("Block with id {} doesn't exist", blockId);
                continue;
            }
            BlockCulling block = (BlockCulling) found.get();
            if (block.cullforge$canCull()) {
                block.cullforge$setCanCull(false);
            }
        }

        CullForge.LOGGER.info("Cached all modded block culling states");
    }
}
