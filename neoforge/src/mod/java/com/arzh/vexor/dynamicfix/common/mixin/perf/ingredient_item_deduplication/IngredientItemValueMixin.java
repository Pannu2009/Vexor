package com.arzh.vexor.dynamicfix.common.mixin.perf.ingredient_item_deduplication;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hands out a copy of the stored stack so callers cannot mutate the original. */
@Mixin(Ingredient.ItemValue.class)
public class IngredientItemValueMixin {

    @ModifyExpressionValue(method = "getItems",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/world/item/crafting/Ingredient$ItemValue;item:Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack dynamicfix$copyStoredStack(ItemStack stored) {
        return stored.copy();
    }
}
