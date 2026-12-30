package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_entity_models;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Shares identical baked cubes instead of allocating a fresh copy per definition. */
@Mixin(CubeDefinition.class)
@ClientOnlyMixin
public class CubeDefinitionMixin {
    @Unique
    private static final ConcurrentHashMap<List<Object>, ModelPart.Cube> dynamicfix$sharedCubes =
            new ConcurrentHashMap<>();

    @WrapOperation(method = "bake", at = @At(value = "NEW",
            target = "(IIFFFFFFFFFZFFLjava/util/Set;)Lnet/minecraft/client/model/geom/ModelPart$Cube;"))
    private ModelPart.Cube dynamicfix$reuseCube(int texU, int texV,
                                                  float originX, float originY, float originZ,
                                                  float sizeX, float sizeY, float sizeZ,
                                                  float growX, float growY, float growZ,
                                                  boolean mirrored, float scaleU, float scaleV,
                                                  Set<?> visibleFaces,
                                                  Operation<ModelPart.Cube> constructor) {
        List<Object> identity = List.of(texU, texV, originX, originY, originZ, sizeX, sizeY, sizeZ,
                growX, growY, growZ, mirrored, scaleU, scaleV, visibleFaces);
        ModelPart.Cube existing = dynamicfix$sharedCubes.get(identity);
        if (existing != null) {
            return existing;
        }
        ModelPart.Cube created = constructor.call(identity.toArray());
        dynamicfix$sharedCubes.put(identity, created);
        return created;
    }
}
