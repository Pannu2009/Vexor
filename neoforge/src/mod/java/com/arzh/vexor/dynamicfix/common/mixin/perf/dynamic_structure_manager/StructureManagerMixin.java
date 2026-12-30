package com.arzh.vexor.dynamicfix.common.mixin.perf.dynamic_structure_manager;

import com.google.common.cache.CacheBuilder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.DataFixer;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Holds structure templates in a soft-valued cache so they can be reclaimed
 * under memory pressure and reloaded on the next request.
 */
@Mixin(StructureTemplateManager.class)
public class StructureManagerMixin {

    @Shadow
    @Final
    @Mutable
    private Map<ResourceLocation, Optional<StructureTemplate>> structureRepository;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void dynamicfix$installSoftCache(ResourceManager resources,
                                             LevelStorageSource.LevelStorageAccess storage,
                                             DataFixer dataFixer, HolderGetter<Block> blockLookup,
                                             CallbackInfo ci) {
        this.structureRepository = CacheBuilder.newBuilder()
                .softValues()
                .<ResourceLocation, Optional<StructureTemplate>>build()
                .asMap();
    }

    /**
     * Loading a template inside Guava's computeIfAbsent would hold a segment
     * lock for the whole load; instead the value is produced first and only
     * then published, with a racing entry winning if one appeared meanwhile.
     */
    @WrapOperation(method = "get",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object dynamicfix$loadWithoutHoldingLock(
            Map<ResourceLocation, Optional<StructureTemplate>> repository, Object key,
            Function<ResourceLocation, Optional<StructureTemplate>> loader, Operation<Object> original) {
        Optional<StructureTemplate> present = repository.get(key);
        if (present != null) {
            return present;
        }
        ResourceLocation id = (ResourceLocation) key;
        Optional<StructureTemplate> loaded = loader.apply(id);
        Optional<StructureTemplate> winner = repository.putIfAbsent(id, loaded);
        return winner == null ? loaded : winner;
    }
}
