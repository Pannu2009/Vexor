package com.arzh.vexor.dynamicfix.common.mixin.perf.ingredient_item_deduplication;

import com.arzh.vexor.dynamicfix.neoforge.recipe.IngredientValueDeduplicator;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Arrays;
import java.util.stream.Stream;

/** Canonicalises ingredient values as they enter an ingredient. */
@Mixin(Ingredient.class)
public class IngredientMixin {
    @ModifyVariable(method = "<init>(Ljava/util/stream/Stream;)V", at = @At("HEAD"),
            argsOnly = true, ordinal = 0)
    private static Stream<? extends Ingredient.Value> dynamicfix$dedupStream(
            Stream<? extends Ingredient.Value> values) {
        return values.map(IngredientValueDeduplicator::deduplicate);
    }

    @ModifyVariable(method = "<init>([Lnet/minecraft/world/item/crafting/Ingredient$Value;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static Ingredient.Value[] dynamicfix$dedupArray(Ingredient.Value[] values) {
        if (values.length == 0) {
            return values;
        }
        return Arrays.stream(values)
                .map(IngredientValueDeduplicator::deduplicate)
                .toArray(Ingredient.Value[]::new);
    }
}
